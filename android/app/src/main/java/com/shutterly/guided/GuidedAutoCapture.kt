package com.shutterly.guided

import android.os.SystemClock
import com.shutterly.camera.CameraSessionManager
import com.shutterly.camera.CapturePhotoOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Configuration for the stability-gated auto-capture state machine. */
data class AutoCaptureConfig(
    val enabled: Boolean = true,
    /** Smoothed pose/framing match score required to arm stability tracking. */
    val captureThreshold: Float = 0.78f,
    /** Score below which an in-progress stability/countdown is cancelled (hysteresis lower bound). */
    val captureExitThreshold: Float = 0.65f,
    /** Continuous time above [captureThreshold] before the countdown starts. */
    val stabilityHoldMs: Long = 800L,
    /** Visible countdown between stability latch and the capture trigger. */
    val countdownMs: Long = 1_500L,
    /** Latch window after a capture (auto or manual) that suppresses duplicate triggers. */
    val cooldownMs: Long = 3_000L,
    /** Minimum smoothed observation confidence required while tracking stability. */
    val minPoseConfidence: Float = 0.45f,
) {
  init {
    require(captureThreshold in 0f..1f) { "captureThreshold must be in [0,1]." }
    require(captureExitThreshold in 0f..captureThreshold) {
      "captureExitThreshold must be in [0, captureThreshold]."
    }
    require(minPoseConfidence in 0f..1f) { "minPoseConfidence must be in [0,1]." }
    require(stabilityHoldMs >= 0L) { "stabilityHoldMs must be non-negative." }
    require(countdownMs >= 0L) { "countdownMs must be non-negative." }
    require(cooldownMs >= 0L) { "cooldownMs must be non-negative." }
  }
}

/** Auto-capture lifecycle exposed in [GuidanceSnapshot.autoCaptureState]. */
enum class AutoCaptureState {
  DISABLED,
  SEARCHING,
  ALIGNING,
  COUNTDOWN,
  COOLDOWN,
}

/** Result of advancing the auto-capture state machine by one frame or manual capture event. */
data class AutoCaptureUpdate(
    val state: AutoCaptureState,
    val countdownSeconds: Int?,
    val shouldCapture: Boolean,
    val cooldownRemainingMs: Long = 0L,
)

/**
 * Pure stability-gated auto-capture state machine.
 *
 * - Requires [AutoCaptureConfig.captureThreshold] continuously for
 *   [AutoCaptureConfig.stabilityHoldMs] before starting the countdown.
 * - Uses [AutoCaptureConfig.captureExitThreshold] hysteresis so small score dips do not reset
 *   stability, while deeper dips cancel an active countdown.
 * - Emits [AutoCaptureUpdate.shouldCapture] exactly once when the countdown completes, then enters
 *   [AutoCaptureState.COOLDOWN] so duplicate captures are suppressed.
 * - Manual overrides must call [onManualCapture] to latch the same cooldown.
 */
class AutoCaptureStateMachine(
    val config: AutoCaptureConfig = AutoCaptureConfig(),
) {
  private var state: AutoCaptureState =
      if (config.enabled) AutoCaptureState.SEARCHING else AutoCaptureState.DISABLED
  private var stableSinceMs: Long? = null
  private var countdownStartedAtMs: Long? = null
  private var cooldownUntilMs: Long? = null

  val currentState: AutoCaptureState
    get() = state

  /** Advances the state machine using a smoothed match score and confidence at [nowMs]. */
  fun update(nowMs: Long, score: Float, confidence: Float): AutoCaptureUpdate {
    if (!config.enabled) {
      reset()
      return AutoCaptureUpdate(AutoCaptureState.DISABLED, countdownSeconds = null, shouldCapture = false)
    }

    val cooldownUntil = cooldownUntilMs
    if (cooldownUntil != null) {
      if (nowMs < cooldownUntil) {
        state = AutoCaptureState.COOLDOWN
        return AutoCaptureUpdate(
            state = AutoCaptureState.COOLDOWN,
            countdownSeconds = null,
            shouldCapture = false,
            cooldownRemainingMs = cooldownUntil - nowMs,
        )
      }
      // Cooldown expired: start a fresh stability window (never re-trigger immediately).
      cooldownUntilMs = null
      stableSinceMs = null
      countdownStartedAtMs = null
      state = AutoCaptureState.ALIGNING
    }

    if (confidence < config.minPoseConfidence) {
      stableSinceMs = null
      countdownStartedAtMs = null
      state = AutoCaptureState.SEARCHING
      return AutoCaptureUpdate(
          state = state,
          countdownSeconds = null,
          shouldCapture = false,
      )
    }

    if (score < config.captureExitThreshold) {
      stableSinceMs = null
      countdownStartedAtMs = null
      state = AutoCaptureState.ALIGNING
      return AutoCaptureUpdate(
          state = state,
          countdownSeconds = null,
          shouldCapture = false,
      )
    }

    val countdownStart = countdownStartedAtMs
    if (countdownStart != null) {
      val elapsed = nowMs - countdownStart
      val remaining = config.countdownMs - elapsed
      if (remaining <= 0L) {
        return trigger(nowMs)
      }
      state = AutoCaptureState.COUNTDOWN
      val seconds = ceilSeconds(remaining)
      return AutoCaptureUpdate(
          state = state,
          countdownSeconds = seconds,
          shouldCapture = false,
      )
    }

    if (score < config.captureThreshold) {
      stableSinceMs = null
      state = AutoCaptureState.ALIGNING
      return AutoCaptureUpdate(
          state = state,
          countdownSeconds = null,
          shouldCapture = false,
      )
    }

    val stableSince = stableSinceMs ?: nowMs.also { stableSinceMs = it }
    val stableForMs = nowMs - stableSince
    if (stableForMs < config.stabilityHoldMs) {
      state = AutoCaptureState.ALIGNING
      return AutoCaptureUpdate(
          state = state,
          countdownSeconds = null,
          shouldCapture = false,
      )
    }

    if (config.countdownMs <= 0L) {
      return trigger(nowMs)
    }
    countdownStartedAtMs = nowMs
    state = AutoCaptureState.COUNTDOWN
    return AutoCaptureUpdate(
        state = state,
        countdownSeconds = ceilSeconds(config.countdownMs),
        shouldCapture = false,
    )
  }

  /** Records a manual shutter press so auto-capture does not immediately fire a duplicate. */
  fun onManualCapture(nowMs: Long): AutoCaptureUpdate {
    stableSinceMs = null
    countdownStartedAtMs = null
    cooldownUntilMs = nowMs + config.cooldownMs
    if (config.enabled) state = AutoCaptureState.COOLDOWN
    return AutoCaptureUpdate(
        state = state,
        countdownSeconds = null,
        shouldCapture = false,
        cooldownRemainingMs = config.cooldownMs,
    )
  }

  /** Clears stability, countdown, and cooldown latches (e.g. when switching references/sessions). */
  fun reset() {
    stableSinceMs = null
    countdownStartedAtMs = null
    cooldownUntilMs = null
    state = if (config.enabled) AutoCaptureState.SEARCHING else AutoCaptureState.DISABLED
  }

  private fun trigger(nowMs: Long): AutoCaptureUpdate {
    cooldownUntilMs = nowMs + config.cooldownMs
    stableSinceMs = null
    countdownStartedAtMs = null
    state = if (config.enabled) AutoCaptureState.COOLDOWN else AutoCaptureState.DISABLED
    return AutoCaptureUpdate(
        state = state,
        countdownSeconds = null,
        shouldCapture = true,
        cooldownRemainingMs = config.cooldownMs,
    )
  }

  private fun ceilSeconds(remainingMs: Long): Int =
      ((remainingMs + 999L) / 1_000L).coerceAtLeast(1L).toInt()
}

/** Minimal capture result returned by a guided capture trigger. */
data class GuidedCaptureResult(
    val mediaUri: String,
    val capturedAtMs: Long,
    val lensFacing: String,
)

/**
 * Native-only capture entry point. Production passes [CameraSessionManagerCaptureTrigger], which
 * calls `CameraSessionManager.capturePhoto` directly in Kotlin so auto-capture never waits on JS.
 */
fun interface GuidedCaptureTrigger {
  suspend fun capture(): GuidedCaptureResult
}

/** Direct adapter from guided auto-capture to the single camera session owner. */
class CameraSessionManagerCaptureTrigger(
    private val cameraSessionManager: CameraSessionManager,
    private val options: CapturePhotoOptions = CapturePhotoOptions(),
) : GuidedCaptureTrigger {
  override suspend fun capture(): GuidedCaptureResult {
    val captured = cameraSessionManager.capturePhoto(options = options, onShutter = null)
    return GuidedCaptureResult(
        mediaUri = captured.mediaUri,
        capturedAtMs = captured.capturedAtMs,
        lensFacing = captured.lensFacing,
    )
  }
}

/** Outcome of one auto or manual guided capture attempt emitted to native listeners/bridge. */
data class GuidedCaptureOutcome(
    val automatic: Boolean,
    val success: Boolean,
    val matchScore: Float?,
    val capturedAtMs: Long?,
    val mediaUri: String? = null,
    val lensFacing: String? = null,
    val errorMessage: String? = null,
)

/** Listener for throttled guidance snapshots and capture completions. */
interface GuidedAutoCaptureListener {
  fun onGuidanceUpdated(snapshot: GuidanceSnapshot) {}

  fun onGuidedCaptureCompleted(outcome: GuidedCaptureOutcome) {}
}

/**
 * Coordinates per-frame guidance with native capture. Each [handleObservation] updates the
 * guidance engine and, when the stability state machine latches, launches [captureTrigger] on
 * [scope] without touching the JS bridge. Manual shutter presses always go through
 * [triggerManualCapture] and latch the same cooldown to prevent an immediate auto duplicate.
 */
class GuidedAutoCaptureController(
    private val guidanceEngine: GuidedGuidanceEngine,
    private val captureTrigger: GuidedCaptureTrigger,
    private val scope: CoroutineScope,
    private val listener: GuidedAutoCaptureListener? = null,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
  private val lock = Any()
  private val captureInFlight = AtomicBoolean(false)

  @Volatile
  var lastSnapshot: GuidanceSnapshot? = null
    private set

  /**
   * Processes one analyzed frame; safe to call from the camera analyzer executor. Frame updates and
   * manual shutter overrides are serialized on [lock] because they arrive on different threads.
   */
  fun handleObservation(observation: GuidedFrameObservation): GuidanceSnapshot =
      synchronized(lock) {
        val update = guidanceEngine.update(observation, observation.frameTimestampMs)
        val snapshot = update.snapshot
        lastSnapshot = snapshot
        listener?.onGuidanceUpdated(snapshot)
        if (update.autoCaptureTriggered) {
          launchCapture(
              automatic = true,
              matchScore = snapshot.overallScore,
              nowMs = observation.frameTimestampMs,
          )
        }
        snapshot
      }

  /**
   * Manual shutter override. Always launches a capture regardless of auto-capture state, and
   * latches the cooldown so an automatic capture does not immediately fire afterwards.
   * Returns false when a guided capture is already in flight, without mutating guidance state.
   */
  fun triggerManualCapture(nowMs: Long = clockMs()): Boolean =
      synchronized(lock) {
        // Reserve the capture slot before mutating cooldown/lastSnapshot so a rejected manual
        // press cannot extend cooldown or clobber the latest guidance snapshot.
        if (!captureInFlight.compareAndSet(false, true)) return false
        try {
          guidanceEngine.notifyManualCapture(nowMs)
          val base =
              lastSnapshot ?: GuidanceSnapshot.empty(nowMs, guidanceEngine.autoCaptureState)
          val updated =
              base.copy(
                  timestampMs = nowMs,
                  countdownSeconds = null,
                  autoCaptureState = guidanceEngine.autoCaptureState,
              )
          lastSnapshot = updated
          launchCapture(
              automatic = false,
              matchScore = updated.overallScore,
              nowMs = nowMs,
              alreadyReserved = true,
          )
        } catch (throwable: Throwable) {
          captureInFlight.set(false)
          throw throwable
        }
      }

  /** Resets stability/countdown/cooldown state, e.g. after switching active reference. */
  fun reset() {
    synchronized(lock) {
      guidanceEngine.reset()
      lastSnapshot = null
    }
  }

  private fun launchCapture(
      automatic: Boolean,
      matchScore: Float?,
      nowMs: Long,
      alreadyReserved: Boolean = false,
  ): Boolean {
    if (!alreadyReserved && !captureInFlight.compareAndSet(false, true)) return false
    try {
      scope.launch {
        val outcome =
            try {
              val result = captureTrigger.capture()
              GuidedCaptureOutcome(
                  automatic = automatic,
                  success = true,
                  matchScore = matchScore,
                  capturedAtMs = result.capturedAtMs,
                  mediaUri = result.mediaUri,
                  lensFacing = result.lensFacing,
              )
            } catch (cancelled: CancellationException) {
              throw cancelled
            } catch (throwable: Throwable) {
              GuidedCaptureOutcome(
                  automatic = automatic,
                  success = false,
                  matchScore = matchScore,
                  capturedAtMs = nowMs,
                  errorMessage = throwable.message ?: throwable.javaClass.simpleName,
              )
            } finally {
              captureInFlight.set(false)
            }
        listener?.onGuidedCaptureCompleted(outcome)
      }
    } catch (throwable: Throwable) {
      captureInFlight.set(false)
      throw throwable
    }
    return true
  }

  companion object {
    /** Wires the controller directly to [CameraSessionManager.capturePhoto]. */
    fun forCameraSession(
        cameraSessionManager: CameraSessionManager,
        guidanceEngine: GuidedGuidanceEngine,
        scope: CoroutineScope,
        listener: GuidedAutoCaptureListener? = null,
        captureOptions: CapturePhotoOptions = CapturePhotoOptions(),
    ): GuidedAutoCaptureController =
        GuidedAutoCaptureController(
            guidanceEngine = guidanceEngine,
            captureTrigger =
                CameraSessionManagerCaptureTrigger(cameraSessionManager, captureOptions),
            scope = scope,
            listener = listener,
        )
  }
}
