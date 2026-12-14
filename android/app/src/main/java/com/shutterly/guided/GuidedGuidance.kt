package com.shutterly.guided

import com.shutterly.media.ReferenceSignature

/** Direction the subject should move to match the reference framing distance. */
enum class DistanceCue {
  UNKNOWN,
  MOVE_CLOSER,
  MOVE_BACK,
  GOOD,
}

/** Direction the subject should move horizontally to match the reference framing. */
enum class HorizontalCue {
  UNKNOWN,
  MOVE_LEFT,
  MOVE_RIGHT,
  CENTERED,
}

/** Direction the subject should move vertically to match the reference framing. */
enum class VerticalCue {
  UNKNOWN,
  MOVE_UP,
  MOVE_DOWN,
  CENTERED,
}

/** Compact guidance payload emitted to the bridge/UI; pixel data never crosses. */
data class GuidanceSnapshot(
    val timestampMs: Long,
    val overallScore: Float,
    val confidence: Float,
    val distanceCue: DistanceCue,
    val horizontalCue: HorizontalCue,
    val verticalCue: VerticalCue,
    val poseCorrectionHint: String?,
    val countdownSeconds: Int?,
    val autoCaptureState: AutoCaptureState,
) {
  companion object {
    fun empty(timestampMs: Long, state: AutoCaptureState): GuidanceSnapshot =
        GuidanceSnapshot(
            timestampMs = timestampMs,
            overallScore = 0f,
            confidence = 0f,
            distanceCue = DistanceCue.UNKNOWN,
            horizontalCue = HorizontalCue.UNKNOWN,
            verticalCue = VerticalCue.UNKNOWN,
            poseCorrectionHint = null,
            countdownSeconds = null,
            autoCaptureState = state,
        )
  }
}

/** Tunables for temporal smoothing, cue hysteresis, and auto-capture gating. */
data class GuidedGuidanceConfig(
    val matchConfig: GuidedPoseMatchConfig = GuidedPoseMatchConfig(),
    /** EMA weight for the new frame (0..1); lower values smooth more aggressively. */
    val smoothingAlpha: Float = 0.35f,
    val minPoseConfidence: Float = 0.45f,
    /** Cue hysteresis exit ratio; cues clear only once offset drops inside tolerance * ratio. */
    val cueHysteresisRatio: Float = 0.65f,
    val autoCapture: AutoCaptureConfig = AutoCaptureConfig(),
) {
  init {
    require(smoothingAlpha in 0f..1f) { "smoothingAlpha must be in [0,1]." }
    require(minPoseConfidence in 0f..1f) { "minPoseConfidence must be in [0,1]." }
    require(cueHysteresisRatio in 0f..1f) { "cueHysteresisRatio must be in [0,1]." }
  }
}

/** One guidance update: the compact snapshot plus whether the auto-capture latch fired. */
data class GuidedGuidanceUpdate(
    val snapshot: GuidanceSnapshot,
    val autoCaptureTriggered: Boolean,
)

/**
 * Pure per-frame guidance engine. Combines [GuidedPoseMatcher] output with EMA smoothing,
 * hysteresis-stabilized cues, and [AutoCaptureStateMachine]. Runs synchronously on the camera
 * analyzer executor with no Android graphics or bridge dependencies.
 */
class GuidedGuidanceEngine(
    reference: ReferenceSignature,
    val config: GuidedGuidanceConfig = GuidedGuidanceConfig(),
    private val matcher: GuidedPoseMatcher = GuidedPoseMatcher(config.matchConfig),
) {
  private val reference: ReferenceSignature = reference.copy()
  private val referenceReady: Boolean =
      GuidedPoseMath.normalize(this.reference.landmarks, config.matchConfig) != null
  private val autoCapture = AutoCaptureStateMachine(config.autoCapture)

  private var smoothedScore: Float? = null
  private var smoothedConfidence: Float? = null
  private var smoothedHorizontalOffset: Float? = null
  private var smoothedVerticalOffset: Float? = null
  private var smoothedScaleRatio: Float? = null
  private var horizontalCue: HorizontalCue = HorizontalCue.UNKNOWN
  private var verticalCue: VerticalCue = VerticalCue.UNKNOWN
  private var distanceCue: DistanceCue = DistanceCue.UNKNOWN

  val isReferenceReady: Boolean
    get() = referenceReady

  val autoCaptureState: AutoCaptureState
    get() = autoCapture.currentState

  /** Processes a display-oriented observation at [nowMs] (defaults to the frame timestamp). */
  fun update(
      observation: GuidedFrameObservation,
      nowMs: Long = observation.frameTimestampMs,
  ): GuidedGuidanceUpdate {
    if (!referenceReady) {
      resetSmoothing()
      val auto = autoCapture.update(nowMs, score = 0f, confidence = 0f)
      return GuidedGuidanceUpdate(
          snapshot =
              GuidanceSnapshot.empty(nowMs, auto.state).copy(confidence = observation.confidence),
          autoCaptureTriggered = auto.shouldCapture,
      )
    }

    val match = matcher.compare(this.reference, observation)
    if (!match.hasPose || observation.confidence < config.minPoseConfidence) {
      resetSmoothing()
      val auto = autoCapture.update(nowMs, score = 0f, confidence = 0f)
      return GuidedGuidanceUpdate(
          snapshot =
              GuidanceSnapshot.empty(nowMs, auto.state).copy(confidence = observation.confidence),
          autoCaptureTriggered = auto.shouldCapture,
      )
    }

    val alpha = config.smoothingAlpha
    smoothedScore = ema(smoothedScore, match.overallScore, alpha)
    smoothedConfidence = ema(smoothedConfidence, observation.confidence, alpha)
    val score = smoothedScore ?: match.overallScore
    val confidence = smoothedConfidence ?: observation.confidence

    if (match.hasFraming) {
      smoothedHorizontalOffset = ema(smoothedHorizontalOffset, match.horizontalOffset, alpha)
      smoothedVerticalOffset = ema(smoothedVerticalOffset, match.verticalOffset, alpha)
      smoothedScaleRatio = ema(smoothedScaleRatio, match.scaleRatio, alpha)
      horizontalCue =
          nextHorizontalCue(
              previous = horizontalCue,
              offset = smoothedHorizontalOffset ?: 0f,
              tolerance = config.matchConfig.horizontalTolerance,
          )
      verticalCue =
          nextVerticalCue(
              previous = verticalCue,
              offset = smoothedVerticalOffset ?: 0f,
              tolerance = config.matchConfig.verticalTolerance,
          )
      distanceCue =
          nextDistanceCue(
              previous = distanceCue,
              scaleRatio = smoothedScaleRatio ?: 1f,
              tolerance = config.matchConfig.scaleTolerance,
          )
    } else {
      smoothedHorizontalOffset = null
      smoothedVerticalOffset = null
      smoothedScaleRatio = null
      horizontalCue = HorizontalCue.UNKNOWN
      verticalCue = VerticalCue.UNKNOWN
      distanceCue = DistanceCue.UNKNOWN
    }

    val auto = autoCapture.update(nowMs, score = score, confidence = confidence)
    val snapshot =
        GuidanceSnapshot(
            timestampMs = nowMs,
            overallScore = score.coerceIn(0f, 1f),
            confidence = confidence.coerceIn(0f, 1f),
            distanceCue = distanceCue,
            horizontalCue = horizontalCue,
            verticalCue = verticalCue,
            poseCorrectionHint = match.poseCorrectionHint,
            countdownSeconds = auto.countdownSeconds,
            autoCaptureState = auto.state,
        )
    return GuidedGuidanceUpdate(
        snapshot = snapshot,
        autoCaptureTriggered = auto.shouldCapture,
    )
  }

  /** Records a manual shutter press so auto-capture enters cooldown instead of double-firing. */
  fun notifyManualCapture(nowMs: Long) {
    autoCapture.onManualCapture(nowMs)
  }

  /** Clears smoothing and auto-capture latches (e.g. when switching active reference). */
  fun reset() {
    resetSmoothing()
    autoCapture.reset()
  }

  private fun resetSmoothing() {
    smoothedScore = null
    smoothedConfidence = null
    smoothedHorizontalOffset = null
    smoothedVerticalOffset = null
    smoothedScaleRatio = null
    horizontalCue = HorizontalCue.UNKNOWN
    verticalCue = VerticalCue.UNKNOWN
    distanceCue = DistanceCue.UNKNOWN
  }

  private fun ema(previous: Float?, value: Float, alpha: Float): Float =
      if (previous == null) value else previous + alpha * (value - previous)

  private fun nextHorizontalCue(
      previous: HorizontalCue,
      offset: Float,
      tolerance: Float,
  ): HorizontalCue {
    val exit = tolerance * config.cueHysteresisRatio
    if (previous == HorizontalCue.MOVE_LEFT && offset > exit) return HorizontalCue.MOVE_LEFT
    if (previous == HorizontalCue.MOVE_RIGHT && offset < -exit) return HorizontalCue.MOVE_RIGHT
    return when {
      offset >= tolerance -> HorizontalCue.MOVE_LEFT
      offset <= -tolerance -> HorizontalCue.MOVE_RIGHT
      else -> HorizontalCue.CENTERED
    }
  }

  private fun nextVerticalCue(
      previous: VerticalCue,
      offset: Float,
      tolerance: Float,
  ): VerticalCue {
    val exit = tolerance * config.cueHysteresisRatio
    if (previous == VerticalCue.MOVE_UP && offset > exit) return VerticalCue.MOVE_UP
    if (previous == VerticalCue.MOVE_DOWN && offset < -exit) return VerticalCue.MOVE_DOWN
    return when {
      offset >= tolerance -> VerticalCue.MOVE_UP
      offset <= -tolerance -> VerticalCue.MOVE_DOWN
      else -> VerticalCue.CENTERED
    }
  }

  private fun nextDistanceCue(
      previous: DistanceCue,
      scaleRatio: Float,
      tolerance: Float,
  ): DistanceCue {
    val deviation = scaleRatio - 1f
    val exit = tolerance * config.cueHysteresisRatio
    if (previous == DistanceCue.MOVE_CLOSER && deviation < -exit) {
      return DistanceCue.MOVE_CLOSER
    }
    if (previous == DistanceCue.MOVE_BACK && deviation > exit) {
      return DistanceCue.MOVE_BACK
    }
    return when {
      deviation > tolerance -> DistanceCue.MOVE_BACK
      deviation < -tolerance -> DistanceCue.MOVE_CLOSER
      else -> DistanceCue.GOOD
    }
  }
}
