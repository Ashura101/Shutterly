package com.shutterly.camera

import android.os.SystemClock
import androidx.camera.core.ImageProxy

/**
 * A live camera analysis frame borrowed for the duration of [CameraFrameSink.onFrame]. The proxy is
 * owned by [CameraSessionManager] and is closed as soon as the sink returns; sinks must not retain
 * it or close it themselves.
 *
 * [rotationDegrees] is the CameraX clockwise rotation required to display the buffer upright, and
 * [isMirrored] is true for front-facing lenses (whose preview is horizontally mirrored). Frames never
 * cross the JS bridge: consumers inside `com.shutterly.guided` read pixels natively.
 */
class CameraAnalysisFrame internal constructor(
    val imageProxy: ImageProxy,
    val cameraId: String,
    val lensFacing: String,
    val rotationDegrees: Int,
    val isMirrored: Boolean,
    val frameTimestampMs: Long,
) {
  val width: Int
    get() = imageProxy.width

  val height: Int
    get() = imageProxy.height
}

/** Native-only consumer of live camera frames (guided CV engine). Must be fast and non-blocking. */
fun interface CameraFrameSink {
  fun onFrame(frame: CameraAnalysisFrame)
}

/** Snapshot of the guided frame stream lifecycle, attachment, and dropped-frame counters. */
data class GuidedFrameStreamStatus(
    val isEnabled: Boolean,
    val isAnalyzerAttached: Boolean,
    val targetFps: Int,
    val cameraId: String?,
    val lensFacing: String?,
    val framesDispatched: Long,
    val framesThrottled: Long,
    val framesDroppedBusy: Long,
)

/** Admission outcome for a single camera frame handed to the guided CV engine. */
internal enum class FrameAdmission {
  /** Dispatch the frame now. */
  ADMITTED,
  /** Too soon after the previous frame; skip it to stay inside the analysis frame budget. */
  THROTTLED,
  /** The engine is still consuming the previous frame; drop this one instead of queuing. */
  BUSY_DROPPED,
}

/**
 * Frame-budget gate for guided CV analysis. Enforces a target frame rate and at most one in-flight
 * frame so stale analysis frames are dropped rather than queued (the same policy CameraX applies
 * with `STRATEGY_KEEP_ONLY_LATEST`, but observable and unit-testable).
 */
internal class FrameStreamBudget(
    targetFps: Int,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
  val targetFps: Int = targetFps.coerceIn(MIN_TARGET_FPS, MAX_TARGET_FPS)

  private val minIntervalMs: Long = (1_000L / this.targetFps).coerceAtLeast(1L)

  private var inFlight = false
  private var lastAdmittedAtMs: Long? = null
  private var dispatched = 0L
  private var throttled = 0L
  private var droppedBusy = 0L

  fun tryAcquire(nowMs: Long = clockMs()): FrameAdmission {
    if (inFlight) {
      droppedBusy += 1
      return FrameAdmission.BUSY_DROPPED
    }
    val last = lastAdmittedAtMs
    if (last != null) {
      val elapsed = nowMs - last
      // Negative elapsed means a backwards clock jump: back-pressure it like a too-soon frame.
      if (elapsed < minIntervalMs) {
        throttled += 1
        return FrameAdmission.THROTTLED
      }
    }
    inFlight = true
    lastAdmittedAtMs = nowMs
    dispatched += 1
    return FrameAdmission.ADMITTED
  }

  fun release() {
    inFlight = false
  }

  fun snapshot(): FrameStreamStats =
      FrameStreamStats(
          dispatched = dispatched,
          throttled = throttled,
          droppedBusy = droppedBusy,
      )

  fun reset() {
    inFlight = false
    lastAdmittedAtMs = null
    dispatched = 0L
    throttled = 0L
    droppedBusy = 0L
  }

  internal data class FrameStreamStats(
      val dispatched: Long,
      val throttled: Long,
      val droppedBusy: Long,
  )

  companion object {
    const val DEFAULT_TARGET_FPS = 20
    const val MIN_TARGET_FPS = 1
    const val MAX_TARGET_FPS = 60
  }
}
