package com.shutterly.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.camera.core.Preview
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import com.shutterly.camera.capabilities.CameraCapabilityRegistry
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Current camera session status exposed across the bridge. */
data class CameraPreviewStatus(
    val isPreviewActive: Boolean,
    val activeCameraId: String?,
    val lensFacing: String?,
    val hasAttachedSurface: Boolean,
    val hasBoundImageCapture: Boolean,
    val sessionState: String = if (isPreviewActive) "PREVIEWING" else "IDLE",
)

/** Metadata returned after a single JPEG smoke-test capture succeeds. */
data class SmokeCaptureResult(
    val filePath: String,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val captureDurationMs: Long,
    val cameraId: String,
)

class CameraPermissionException(message: String) : SecurityException(message)

class CameraSessionException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

/**
 * Single process-wide owner of camera hardware access ([android.hardware.camera2.CameraManager] and
 * CameraX [androidx.camera.lifecycle.ProcessCameraProvider]). All other packages must delegate
 * camera operations here.
 */
class CameraSessionManager internal constructor(
    private val appContext: Context,
    private val backend: CameraSessionBackend,
    val capabilityRegistry: CameraCapabilityRegistry = CameraCapabilityRegistry(),
    private val permissionChecker: () -> Boolean = {
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) ==
          PackageManager.PERMISSION_GRANTED
    },
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val recoveryDelaysMs: List<Long> = DEFAULT_RECOVERY_DELAYS_MS,
) {

  private data class DesiredPreviewConfig(
      val lifecycleOwnerRef: WeakReference<LifecycleOwner>,
      val cameraId: String?,
      val lensFacing: String,
      val aspectRatio: String,
  )

  private val sessionMutex = Mutex()
  private val stateMachine = CameraSessionStateMachine()
  private val scope = CoroutineScope(SupervisorJob() + defaultDispatcher)
  private val latestRequestId = AtomicLong(0L)

  val sessionState: StateFlow<CameraSessionState> = stateMachine.state

  @Volatile private var activeSession: BoundCameraSession? = null
  @Volatile private var surfaceProvider: Preview.SurfaceProvider? = null
  @Volatile private var activeCameraId: String? = null
  @Volatile private var activeLensFacing: String? = null
  @Volatile private var desiredConfig: DesiredPreviewConfig? = null
  @Volatile private var isForegroundActive: Boolean = true
  @Volatile private var wasStoppedInBackground: Boolean = false
  @Volatile private var lastClosedInBackground: Boolean = false
  @Volatile private var recoveryAttemptCount: Int = 0

  private var observedLifecycleOwnerRef: WeakReference<LifecycleOwner>? = null
  private var lifecycleUnsubscribe: (() -> Unit)? = null
  private var cameraStateUnsubscribe: (() -> Unit)? = null
  private var recoveryJob: Job? = null

  /** Inspects all logical and physical cameras and populates [capabilityRegistry]. */
  suspend fun inspectCapabilities(forceRefresh: Boolean = true): CameraCapabilityMatrixSnapshot =
      withContext(defaultDispatcher) {
        capabilityRegistry.getOrInspect(forceRefresh = forceRefresh) {
          backend.inspectCapabilities()
        }
      }

  /** Returns the cached capability matrix or inspects once if not yet populated. */
  suspend fun ensureCapabilitiesCached(): CameraCapabilityMatrixSnapshot =
      inspectCapabilities(forceRefresh = false)

  /** Attaches the active Fabric PreviewView surface provider to any active or future Preview. */
  fun attachPreviewSurface(provider: Preview.SurfaceProvider) {
    surfaceProvider = provider
    activeSession?.setSurfaceProvider(provider)
  }

  /** Detaches a PreviewView surface provider when its native view unmounts. */
  fun detachPreviewSurface(provider: Preview.SurfaceProvider) {
    if (surfaceProvider === provider) {
      surfaceProvider = null
      activeSession?.setSurfaceProvider(null)
    }
  }

  fun hasCameraPermission(): Boolean = permissionChecker()

  fun getStatus(): CameraPreviewStatus {
    val state = stateMachine.current
    val previewActive =
        activeSession != null &&
            (state is CameraSessionState.Previewing ||
                state is CameraSessionState.Capturing ||
                state is CameraSessionState.Recording)
    return CameraPreviewStatus(
        isPreviewActive = previewActive,
        activeCameraId = activeCameraId,
        lensFacing = activeLensFacing,
        hasAttachedSurface = surfaceProvider != null,
        hasBoundImageCapture = activeSession != null,
        sessionState = state.stateName,
    )
  }

  /**
   * Binds CameraX Preview and ImageCapture to [lifecycleOwner] for the requested [cameraId] or
   * [lensFacing] (`BACK` / `FRONT`). Rapid consecutive calls coalesce to the latest request so
   * stale bindings are skipped cleanly.
   */
  suspend fun startPreview(
      lifecycleOwner: LifecycleOwner,
      cameraId: String? = null,
      lensFacing: String = "BACK",
      aspectRatio: String = ASPECT_RATIO_4_3,
  ): CameraPreviewStatus {
    if (!hasCameraPermission()) {
      stateMachine.tryTransitionTo(
          CameraSessionState.Error(
              code = CameraErrorCode.PERMISSION_DENIED,
              message = "CAMERA permission must be granted before starting camera preview.",
              recoverable = false,
              cameraId = cameraId,
          ),
      )
      throw CameraPermissionException(
          "CAMERA permission must be granted before starting camera preview.",
      )
    }

    val normalizedFacing = if (lensFacing.equals("FRONT", ignoreCase = true)) "FRONT" else "BACK"
    val normalizedRatio = normalizeAspectRatio(aspectRatio)
    val config =
        DesiredPreviewConfig(
            lifecycleOwnerRef = WeakReference(lifecycleOwner),
            cameraId = cameraId?.trim()?.takeIf(String::isNotEmpty),
            lensFacing = normalizedFacing,
            aspectRatio = normalizedRatio,
        )

    val requestId = latestRequestId.incrementAndGet()
    cancelRecoveryJob()
    recoveryAttemptCount = 0
    wasStoppedInBackground = false
    lastClosedInBackground = false
    desiredConfig = config

    return sessionMutex.withLock {
      if (requestId != latestRequestId.get()) {
        return@withLock getStatus()
      }
      bindDesiredConfigLocked(config = config, requestId = requestId, isRecovery = false)
    }
  }

  /** Unbinds all CameraX use cases and resets session state to [CameraSessionState.Idle]. */
  suspend fun stopPreview(): CameraPreviewStatus {
    latestRequestId.incrementAndGet()
    cancelRecoveryJob()
    desiredConfig = null
    wasStoppedInBackground = false
    lastClosedInBackground = false
    recoveryAttemptCount = 0

    return sessionMutex.withLock {
      withContext(mainDispatcher) {
        detachCameraStateObserver()
        detachLifecycleObserver()
        activeSession?.setSurfaceProvider(null)
        backend.unbindAll()
        activeSession = null
        activeCameraId = null
        activeLensFacing = null
        stateMachine.resetToIdle()
        Log.i(TAG, "Stopped CameraX preview")
        getStatus()
      }
    }
  }

  /** Captures a single JPEG photo using the currently bound session. */
  suspend fun captureSmokeJpeg(): SmokeCaptureResult =
      sessionMutex.withLock {
        if (!hasCameraPermission()) {
          throw CameraPermissionException(
              "CAMERA permission must be granted before capturing a photo.",
          )
        }
        val session =
            activeSession
                ?: throw CameraSessionException(
                    "Camera preview must be active before running smoke JPEG capture.",
                )
        val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
        val lensFacing = activeLensFacing ?: "BACK"

        val outputDir = File(appContext.cacheDir, SMOKE_CAPTURE_DIR).apply { mkdirs() }
        val outputFile = File(outputDir, "shutterly_smoke_${System.currentTimeMillis()}.jpg")

        if (stateMachine.current is CameraSessionState.Previewing) {
          stateMachine.tryTransitionTo(CameraSessionState.Capturing(cameraId, lensFacing))
        }

        try {
          val result = session.captureJpegToFile(outputFile)
          if (stateMachine.current is CameraSessionState.Capturing && activeSession === session) {
            stateMachine.tryTransitionTo(CameraSessionState.Previewing(cameraId, lensFacing))
          }
          Log.i(
              TAG,
              "Smoke JPEG saved: path=${result.filePath} ${result.width}x${result.height} " +
                  "bytes=${result.fileSizeBytes} durationMs=${result.captureDurationMs}",
          )
          result
        } catch (t: Throwable) {
          if (stateMachine.current is CameraSessionState.Capturing) {
            if (activeSession === session) {
              stateMachine.tryTransitionTo(CameraSessionState.Previewing(cameraId, lensFacing))
            } else {
              stateMachine.tryTransitionTo(
                  CameraSessionState.Error(
                      code = CameraErrorCode.RECOVERABLE_ERROR,
                      message = t.message ?: "Capture aborted by session change",
                      recoverable = true,
                      cameraId = cameraId,
                  ),
              )
            }
          }
          throw t
        }
      }

  private suspend fun bindDesiredConfigLocked(
      config: DesiredPreviewConfig,
      requestId: Long,
      isRecovery: Boolean,
  ): CameraPreviewStatus {
    if (requestId != latestRequestId.get()) {
      return getStatus()
    }
    val lifecycleOwner =
        config.lifecycleOwnerRef.get()
            ?: run {
              stateMachine.tryTransitionTo(
                  CameraSessionState.Error(
                      code = CameraErrorCode.CAMERA_DISABLED,
                      message = "LifecycleOwner is no longer available.",
                      recoverable = false,
                      cameraId = config.cameraId,
                  ),
              )
              throw CameraSessionException("LifecycleOwner is no longer available.")
            }

    if (!isRecovery) {
      stateMachine.tryTransitionTo(
          CameraSessionState.Opening(
              cameraId = config.cameraId,
              lensFacing = config.lensFacing,
          ),
      )
    }

    return withContext(mainDispatcher) {
      if (requestId != latestRequestId.get()) {
        return@withContext getStatus()
      }

      detachCameraStateObserver()
      activeSession = null
      ensureLifecycleObserver(lifecycleOwner)
      isForegroundActive = backend.isLifecycleAtLeastStarted(lifecycleOwner)

      val session =
          try {
            backend.bindSession(
                lifecycleOwner = lifecycleOwner,
                cameraId = config.cameraId,
                lensFacing = config.lensFacing,
                aspectRatio = config.aspectRatio,
                surfaceProvider = surfaceProvider,
            )
          } catch (t: Throwable) {
            if (requestId != latestRequestId.get()) {
              return@withContext getStatus()
            }
            stateMachine.tryTransitionTo(
                CameraSessionState.Error(
                    code = CameraErrorCode.STREAM_CONFIGURATION,
                    message = t.message ?: "Failed to bind CameraX use cases",
                    recoverable = true,
                    cameraId = config.cameraId,
                ),
            )
            throw CameraSessionException("Failed to bind CameraX preview", t)
          }

      if (requestId != latestRequestId.get()) {
        backend.unbindAll()
        return@withContext getStatus()
      }

      val resolvedId = session.resolvedCameraId ?: config.cameraId ?: "unknown"
      activeSession = session
      activeCameraId = resolvedId
      activeLensFacing = config.lensFacing

      cameraStateUnsubscribe =
          session.observeCameraState { event ->
            handleCameraHardwareState(session, config, event)
          }

      if (stateMachine.current is CameraSessionState.Opening ||
          stateMachine.current is CameraSessionState.Recovering) {
        stateMachine.tryTransitionTo(
            CameraSessionState.Previewing(
                cameraId = resolvedId,
                lensFacing = config.lensFacing,
            ),
        )
      }

      Log.i(
          TAG,
          "Started CameraX preview: cameraId=$resolvedId lensFacing=${config.lensFacing} " +
              "aspectRatio=${config.aspectRatio} surfaceAttached=${surfaceProvider != null}",
      )
      getStatus()
    }
  }

  private fun handleCameraHardwareState(
      session: BoundCameraSession,
      config: DesiredPreviewConfig,
      event: CameraHardwareStateEvent,
  ) {
    if (activeSession !== session || desiredConfig == null) {
      return
    }

    val resolvedId = session.resolvedCameraId ?: config.cameraId ?: "unknown"

    if (event.errorCode != null) {
      val reason = event.errorMessage ?: "Camera error ${event.errorCode}"
      if (!event.isRecoverableError) {
        cancelRecoveryJob()
        stateMachine.tryTransitionTo(
            CameraSessionState.Error(
                code = event.errorCode,
                message = reason,
                recoverable = false,
                cameraId = resolvedId,
            ),
        )
        return
      }

      if (!isForegroundActive) {
        cancelRecoveryJob()
        stateMachine.tryTransitionTo(
            CameraSessionState.Recovering(
                cameraId = resolvedId,
                lensFacing = config.lensFacing,
                reason = reason,
                attempt = 0,
            ),
        )
        return
      }

      val nextAttempt = recoveryAttemptCount + 1
      if (nextAttempt > recoveryDelaysMs.size) {
        cancelRecoveryJob()
        stateMachine.tryTransitionTo(
            CameraSessionState.Error(
                code = CameraErrorCode.RECOVERY_EXHAUSTED,
                message = "Camera recovery exhausted after ${recoveryDelaysMs.size} attempts: $reason",
                recoverable = false,
                cameraId = resolvedId,
            ),
        )
        return
      }

      recoveryAttemptCount = nextAttempt
      stateMachine.tryTransitionTo(
          CameraSessionState.Recovering(
              cameraId = resolvedId,
              lensFacing = config.lensFacing,
              reason = reason,
              attempt = nextAttempt,
          ),
      )
      scheduleRecovery(config, nextAttempt)
      return
    }

    if (event.isOpen) {
      recoveryAttemptCount = 0
      lastClosedInBackground = false
      val cur = stateMachine.current
      if (cur is CameraSessionState.Opening || cur is CameraSessionState.Recovering) {
        stateMachine.tryTransitionTo(
            CameraSessionState.Previewing(
                cameraId = resolvedId,
                lensFacing = config.lensFacing,
            ),
        )
      }
      return
    }

    if (event.isClosed && !isForegroundActive) {
      lastClosedInBackground = true
    }
  }

  private fun scheduleRecovery(config: DesiredPreviewConfig, attempt: Int) {
    cancelRecoveryJob()
    val expectedRequestId = latestRequestId.get()
    val delayMs = recoveryDelaysMs.getOrElse(attempt - 1) { recoveryDelaysMs.lastOrNull() ?: 1000L }

    recoveryJob =
        scope.launch {
          if (delayMs > 0L) {
            delay(delayMs)
          }
          runRecoveryAttempt(config, expectedRequestId, attempt)
        }
  }

  private suspend fun runRecoveryAttempt(
      config: DesiredPreviewConfig,
      expectedRequestId: Long,
      attempt: Int,
  ) {
    try {
      sessionMutex.withLock {
        if (expectedRequestId != latestRequestId.get() ||
            desiredConfig !== config ||
            !isForegroundActive) {
          return@withLock
        }
        bindDesiredConfigLocked(
            config = config,
            requestId = expectedRequestId,
            isRecovery = true,
        )
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (t: Throwable) {
      if (expectedRequestId != latestRequestId.get() || desiredConfig !== config || !isForegroundActive) {
        return
      }
      val nextAttempt = attempt + 1
      if (nextAttempt <= recoveryDelaysMs.size) {
        recoveryAttemptCount = nextAttempt
        stateMachine.tryTransitionTo(
            CameraSessionState.Recovering(
                cameraId = config.cameraId,
                lensFacing = config.lensFacing,
                reason = t.message ?: "Recovery bind failed",
                attempt = nextAttempt,
            ),
        )
        scheduleRecovery(config, nextAttempt)
      } else {
        stateMachine.tryTransitionTo(
            CameraSessionState.Error(
                code = CameraErrorCode.RECOVERY_EXHAUSTED,
                message = t.message ?: "Camera recovery failed after $attempt attempts",
                recoverable = false,
                cameraId = config.cameraId,
            ),
        )
      }
    }
  }

  private fun ensureLifecycleObserver(lifecycleOwner: LifecycleOwner) {
    if (observedLifecycleOwnerRef?.get() === lifecycleOwner && lifecycleUnsubscribe != null) {
      return
    }
    detachLifecycleObserver()
    observedLifecycleOwnerRef = WeakReference(lifecycleOwner)
    lifecycleUnsubscribe =
        backend.registerLifecycleObserver(
            lifecycleOwner = lifecycleOwner,
            callbacks =
                object : SessionLifecycleCallbacks {
                  override fun onForegroundStarted(isResumed: Boolean) {
                    handleForegroundStarted(isResumed)
                  }

                  override fun onBackgroundStopped() {
                    handleBackgroundStopped()
                  }

                  override fun onLifecycleDestroyed() {
                    handleLifecycleDestroyed()
                  }
                },
        )
  }

  private fun handleForegroundStarted(isResumed: Boolean) {
    isForegroundActive = true
    val config = desiredConfig ?: return
    val currentState = stateMachine.current
    val needsRecovery =
        currentState is CameraSessionState.Recovering ||
            (currentState is CameraSessionState.Error && currentState.recoverable) ||
            activeSession == null ||
            (wasStoppedInBackground &&
                lastClosedInBackground &&
                isResumed &&
                currentState !is CameraSessionState.Previewing)

    if (isResumed) {
      wasStoppedInBackground = false
    }

    if (needsRecovery && recoveryJob?.isActive != true) {
      wasStoppedInBackground = false
      lastClosedInBackground = false
      val nextAttempt = 1
      recoveryAttemptCount = nextAttempt
      stateMachine.tryTransitionTo(
          CameraSessionState.Recovering(
              cameraId = activeCameraId ?: config.cameraId,
              lensFacing = config.lensFacing,
              reason = "Foreground lifecycle recovery",
              attempt = nextAttempt,
          ),
      )
      val expectedRequestId = latestRequestId.get()
      recoveryJob = scope.launch { runRecoveryAttempt(config, expectedRequestId, nextAttempt) }
    }
  }

  private fun handleBackgroundStopped() {
    isForegroundActive = false
    cancelRecoveryJob()
    if (desiredConfig != null) {
      wasStoppedInBackground = true
    }
  }

  private fun handleLifecycleDestroyed() {
    isForegroundActive = false
    latestRequestId.incrementAndGet()
    cancelRecoveryJob()
    desiredConfig = null
    wasStoppedInBackground = false
    lastClosedInBackground = false
    detachCameraStateObserver()
    detachLifecycleObserver()
    activeSession = null
    activeCameraId = null
    activeLensFacing = null
    stateMachine.resetToIdle()
  }

  private fun detachCameraStateObserver() {
    cameraStateUnsubscribe?.invoke()
    cameraStateUnsubscribe = null
  }

  private fun detachLifecycleObserver() {
    lifecycleUnsubscribe?.invoke()
    lifecycleUnsubscribe = null
    observedLifecycleOwnerRef = null
  }

  private fun cancelRecoveryJob() {
    recoveryJob?.cancel()
    recoveryJob = null
  }

  private fun normalizeAspectRatio(aspectRatio: String?): String =
      when (aspectRatio) {
        ASPECT_RATIO_16_9 -> ASPECT_RATIO_16_9
        ASPECT_RATIO_1_1 -> ASPECT_RATIO_1_1
        ASPECT_RATIO_FULL -> ASPECT_RATIO_FULL
        else -> ASPECT_RATIO_4_3
      }

  companion object {
    private const val TAG = "ShutterlyCameraSession"
    private const val SMOKE_CAPTURE_DIR = "smoke_captures"

    const val ASPECT_RATIO_4_3 = "4:3"
    const val ASPECT_RATIO_16_9 = "16:9"
    const val ASPECT_RATIO_1_1 = "1:1"
    const val ASPECT_RATIO_FULL = "full"

    private val DEFAULT_RECOVERY_DELAYS_MS = listOf(250L, 500L, 1000L)

    @Volatile private var instance: CameraSessionManager? = null

    fun getInstance(context: Context): CameraSessionManager =
        instance
            ?: synchronized(this) {
              instance
                  ?: run {
                    val appCtx = context.applicationContext
                    val ioExecutor: Executor = Executors.newSingleThreadExecutor()
                    CameraSessionManager(
                            appContext = appCtx,
                            backend = AndroidCameraXSessionBackend(appCtx, ioExecutor),
                        )
                        .also { instance = it }
                  }
            }
  }
}
