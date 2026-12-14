package com.shutterly.guided

import android.content.Context
import android.util.Log
import com.shutterly.camera.CameraAnalysisFrame
import com.shutterly.camera.CameraFrameSink
import com.shutterly.camera.CameraSessionManager
import com.shutterly.media.CreateGuidedSessionRequest
import com.shutterly.media.GuidedAttempt
import com.shutterly.media.GuidedReference
import com.shutterly.media.GuidedSession
import com.shutterly.media.GuidedSessionRepository
import com.shutterly.media.GuidedSessionStatus
import com.shutterly.media.RecordGuidedAttemptRequest
import com.shutterly.media.ReferenceAnalysisState
import com.shutterly.media.ReferenceSignature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates one active guided session natively: attaches a [GuidedFrameStreamAnalyzer] to the
 * camera frame stream, builds a fresh [GuidedGuidanceEngine]/[GuidedAutoCaptureController] per
 * active reference or config change, records completed captures as session attempts, and emits
 * compact throttled events through [listener]. Raw camera frames never leave this package.
 */
class GuidedSessionCoordinator(
    private val cameraSessionManager: CameraSessionManager,
    private val repository: GuidedSessionRepository,
    private val scope: CoroutineScope,
    private val captureTrigger: GuidedCaptureTrigger,
    private val analyzerFactory: () -> GuidedFrameStreamAnalyzer,
    initialSettings: GuidedRuntimeSettings = GuidedRuntimeSettings(),
    private val engineFactory: (ReferenceSignature, GuidedGuidanceConfig) -> GuidedGuidanceEngine =
        { signature, config -> GuidedGuidanceEngine(signature, config) },
    private val guidanceEventMinIntervalMs: Long = DEFAULT_GUIDANCE_EVENT_MIN_INTERVAL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) : GuidedSessionController {

  constructor(
      context: Context,
      cameraSessionManager: CameraSessionManager,
      repository: GuidedSessionRepository,
      scope: CoroutineScope,
  ) : this(
      cameraSessionManager = cameraSessionManager,
      repository = repository,
      scope = scope,
      captureTrigger = CameraSessionManagerCaptureTrigger(cameraSessionManager),
      analyzerFactory = { GuidedFrameAnalyzer(context.applicationContext) },
  )

  private val mutex = Mutex()
  private val throttleLock = Any()
  private var lastGuidanceEmittedAtMs: Long? = null
  private var lastEmittedAutoCaptureState: AutoCaptureState? = null
  private var lastEmittedCountdownSeconds: Int? = null

  @Volatile private var currentSettings: GuidedRuntimeSettings = initialSettings
  @Volatile private var activeRuntime: ActiveRuntime? = null
  @Volatile override var listener: GuidedSessionListener? = null

  override val activeSessionId: String?
    get() = activeRuntime?.session?.id

  override val activeReferenceId: String?
    get() = activeRuntime?.reference?.id

  override fun getCaptureSettings(): GuidedRuntimeSettings = currentSettings

  override suspend fun startSession(request: GuidedStartSessionRequest): GuidedSession =
      mutex.withLock {
        if (activeRuntime != null) {
          throw IllegalStateException("A guided session is already active.")
        }
        val targetFps = request.targetFps ?: GuidedStartSessionRequest.DEFAULT_TARGET_FPS
        require(
            targetFps in GuidedStartSessionRequest.MIN_TARGET_FPS..GuidedStartSessionRequest.MAX_TARGET_FPS,
        ) {
          "targetFps must be between ${GuidedStartSessionRequest.MIN_TARGET_FPS} and " +
              "${GuidedStartSessionRequest.MAX_TARGET_FPS}."
        }

        val session =
            if (request.sessionId != null) {
              val existingId = request.sessionId.trim()
              require(existingId.isNotEmpty()) { "sessionId must not be blank." }
              val existing =
                  repository.getSession(existingId)
                      ?: throw NoSuchElementException("Guided session '$existingId' was not found.")
              if (existing.status != GuidedSessionStatus.ACTIVE) {
                throw IllegalStateException(
                    "Guided session '$existingId' is ${existing.status} and cannot be started.",
                )
              }
              existing
            } else {
              val referenceIds =
                  request.referenceIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
              require(referenceIds.isNotEmpty()) {
                "A guided session requires at least one reference."
              }
              repository.createSession(
                  CreateGuidedSessionRequest(
                      referenceIds = referenceIds,
                      title = request.title?.trim()?.takeIf { it.isNotEmpty() },
                      activeReferenceId =
                          request.activeReferenceId?.trim()?.takeIf { it.isNotEmpty() },
                  ),
              )
            }

        val activeReferenceId =
            session.activeReferenceId
                ?: session.referenceIds.firstOrNull()
                ?: throw IllegalStateException("Guided session '${session.id}' has no references.")
        val reference =
            repository.getReference(activeReferenceId)
                ?: throw NoSuchElementException("Reference '$activeReferenceId' was not found.")
        requireReadySignature(reference)

        val analyzer = analyzerFactory()
        val runtime =
            ActiveRuntime(
                session = session,
                reference = reference,
                analyzer = analyzer,
                controller = buildController(session, reference, currentSettings),
            )

        try {
          analyzer.start()
          activeRuntime = runtime
          synchronized(throttleLock) { resetGuidanceThrottleLocked() }
          cameraSessionManager.startGuidedFrameStream(
              sink = createFrameSink(),
              targetFps = targetFps,
          )
        } catch (throwable: Throwable) {
          activeRuntime = null
          runCatching { analyzer.close() }
          runCatching { cameraSessionManager.stopGuidedFrameStream() }
          throw throwable
        }

        listener?.onGuidedSessionUpdated(session, GuidedSessionUpdateReason.SESSION_STARTED)
        session
      }

  override suspend fun stopSession(sessionId: String?, complete: Boolean): GuidedSession? =
      mutex.withLock {
        val runtime = activeRuntime
        val targetId =
            sessionId?.trim()?.takeIf { it.isNotEmpty() } ?: runtime?.session?.id ?: return@withLock null
        if (runtime != null && runtime.session.id == targetId) {
          activeRuntime = null
          synchronized(throttleLock) { resetGuidanceThrottleLocked() }
          runCatching { runtime.analyzer.close() }
          runCatching { cameraSessionManager.stopGuidedFrameStream() }
        }
        var session =
            repository.getSession(targetId)
                ?: return@withLock null
        if (complete && session.status == GuidedSessionStatus.ACTIVE) {
          session = repository.completeSession(targetId)
        }
        listener?.onGuidedSessionUpdated(session, GuidedSessionUpdateReason.SESSION_STOPPED)
        session
      }

  override suspend fun selectActiveReference(
      sessionId: String,
      referenceId: String,
  ): GuidedSession = mutex.withLock {
    val normalizedSessionId = sessionId.trim()
    val normalizedReferenceId = referenceId.trim()
    require(normalizedSessionId.isNotEmpty() && normalizedReferenceId.isNotEmpty()) {
      "sessionId and referenceId must not be blank."
    }
    val reference =
        repository.getReference(normalizedReferenceId)
            ?: throw NoSuchElementException("Reference '$normalizedReferenceId' was not found.")
    requireReadySignature(reference)

    val updated =
        repository.selectActiveReference(normalizedSessionId, normalizedReferenceId)
    val runtime = activeRuntime
    if (runtime != null && runtime.session.id == updated.id) {
      val controller = buildController(updated, reference, currentSettings)
      runtime.reference = reference
      runtime.session = updated
      runtime.controller = controller
      synchronized(throttleLock) { resetGuidanceThrottleLocked() }
    }
    listener?.onGuidedSessionUpdated(updated, GuidedSessionUpdateReason.REFERENCE_SELECTED)
    updated
  }

  override suspend fun configure(patch: GuidedRuntimeSettingsPatch): GuidedRuntimeSettings =
      mutex.withLock {
        val updated = currentSettings.apply(patch)
        val runtime = activeRuntime
        if (runtime != null) {
          val controller = buildController(runtime.session, runtime.reference, updated)
          currentSettings = updated
          runtime.controller = controller
          synchronized(throttleLock) { resetGuidanceThrottleLocked() }
        } else {
          currentSettings = updated
        }
        updated
      }

  override fun triggerManualCapture(): Boolean {
    val runtime = activeRuntime ?: return false
    return runtime.controller.triggerManualCapture()
  }

  override fun close() {
    val runtime = activeRuntime
    activeRuntime = null
    synchronized(throttleLock) { resetGuidanceThrottleLocked() }
    if (runtime != null) {
      runCatching { runtime.analyzer.close() }
      runCatching { runBlocking { cameraSessionManager.stopGuidedFrameStream() } }
    }
  }

  private fun createFrameSink(): CameraFrameSink =
      CameraFrameSink { frame: CameraAnalysisFrame ->
        val runtime = activeRuntime ?: return@CameraFrameSink
        runCatching { runtime.analyzer.analyze(frame, runtime.frameListener) }
            .onFailure { throwable ->
              Log.w(TAG, "Guided frame analysis failed: ${throwable.message}", throwable)
            }
      }

  private fun buildController(
      session: GuidedSession,
      reference: GuidedReference,
      settings: GuidedRuntimeSettings,
  ): GuidedAutoCaptureController {
    val signature = requireReadySignature(reference)
    val engine = engineFactory(signature, settings.toGuidanceConfig())
    val captureListener =
        object : GuidedAutoCaptureListener {
          override fun onGuidanceUpdated(snapshot: GuidanceSnapshot) {
            emitGuidanceThrottled(session.id, reference.id, snapshot)
          }

          override fun onGuidedCaptureCompleted(outcome: GuidedCaptureOutcome) {
            handleCaptureCompleted(session.id, reference.id, outcome)
          }
        }
    return GuidedAutoCaptureController(
        guidanceEngine = engine,
        captureTrigger = captureTrigger,
        scope = scope,
        listener = captureListener,
    )
  }

  private fun resetGuidanceThrottleLocked() {
    lastGuidanceEmittedAtMs = null
    lastEmittedAutoCaptureState = null
    lastEmittedCountdownSeconds = null
  }

  private fun emitGuidanceThrottled(
      sessionId: String,
      referenceId: String,
      snapshot: GuidanceSnapshot,
  ) {
    val shouldEmit =
        synchronized(throttleLock) {
          val timestamp = snapshot.timestampMs
          val last = lastGuidanceEmittedAtMs
          val withinThrottleWindow =
              last != null && timestamp >= last && timestamp - last < guidanceEventMinIntervalMs
          val stateChanged = lastEmittedAutoCaptureState != snapshot.autoCaptureState
          val countdownChanged = lastEmittedCountdownSeconds != snapshot.countdownSeconds
          // Always surface auto-capture state/countdown transitions (e.g. COUNTDOWN -> COOLDOWN)
          // so terminal outcomes are never swallowed by the 100 ms frame throttle.
          if (withinThrottleWindow && !stateChanged && !countdownChanged) {
            false
          } else {
            lastGuidanceEmittedAtMs = timestamp
            lastEmittedAutoCaptureState = snapshot.autoCaptureState
            lastEmittedCountdownSeconds = snapshot.countdownSeconds
            true
          }
        }
    if (shouldEmit) {
      listener?.onGuidanceUpdated(sessionId, referenceId, snapshot)
    }
  }

  private fun handleCaptureCompleted(
      sessionId: String,
      referenceId: String,
      outcome: GuidedCaptureOutcome,
  ) {
    scope.launch {
      var attemptId: String? = null
      if (outcome.success && !outcome.mediaUri.isNullOrBlank()) {
        try {
          val updated =
              repository.recordAttempt(
                  RecordGuidedAttemptRequest(
                      sessionId = sessionId,
                      mediaUri = outcome.mediaUri,
                      capturedAtMs = outcome.capturedAtMs ?: clockMs(),
                      matchScore = outcome.matchScore,
                      autoCaptured = outcome.automatic,
                      lensFacing = outcome.lensFacing ?: GuidedAttempt.LENS_FACING_BACK,
                      referenceId = referenceId,
                  ),
              )
          attemptId = updated.attempts.lastOrNull { it.mediaUri == outcome.mediaUri }?.attemptId
          listener?.onGuidedSessionUpdated(updated, GuidedSessionUpdateReason.ATTEMPT_RECORDED)
        } catch (throwable: Throwable) {
          Log.w(TAG, "Failed to record guided attempt: ${throwable.message}", throwable)
        }
      }
      listener?.onGuidedCaptureCompleted(sessionId, attemptId, outcome)
    }
  }

  private fun requireReadySignature(reference: GuidedReference): ReferenceSignature {
    if (reference.analysisState != ReferenceAnalysisState.READY) {
      throw IllegalStateException(
          "Reference '${reference.id}' is ${reference.analysisState}; prepare its cutout first.",
      )
    }
    val signature =
        reference.signature
            ?: throw IllegalStateException(
                "Reference '${reference.id}' is missing its pose signature.",
            )
    if (GuidedPoseMath.normalize(signature.landmarks) == null) {
      throw IllegalStateException(
          "Reference '${reference.id}' pose is missing visible shoulders or hips; " +
              "re-analyze the reference photo.",
      )
    }
    return signature
  }

  /**
   * Active session runtime. The frame listener resolves the current runtime's controller lazily so
   * reference/config swaps take effect without reattaching the camera frame sink.
   */
  private inner class ActiveRuntime(
      session: GuidedSession,
      reference: GuidedReference,
      val analyzer: GuidedFrameStreamAnalyzer,
      controller: GuidedAutoCaptureController,
  ) {
    @Volatile var session: GuidedSession = session
    @Volatile var reference: GuidedReference = reference
    @Volatile var controller: GuidedAutoCaptureController = controller

    val frameListener: GuidedFrameListener =
        object : GuidedFrameListener {
          override fun onFrameAnalyzed(observation: GuidedFrameObservation) {
            activeRuntime?.controller?.handleObservation(observation)
          }

          override fun onFrameAnalysisFailed(reason: String) {
            Log.w(TAG, "Guided frame analysis skipped: $reason")
          }
        }
  }

  companion object {
    private const val TAG = "GuidedSessionCoordinator"
    const val DEFAULT_GUIDANCE_EVENT_MIN_INTERVAL_MS = 100L
  }
}
