package com.shutterly.guided

/** Partial update for auto-capture and guidance sensitivity tunables exposed over the bridge. */
data class GuidedRuntimeSettingsPatch(
    val autoCaptureEnabled: Boolean? = null,
    val captureThreshold: Float? = null,
    val captureExitThreshold: Float? = null,
    val stabilityHoldMs: Long? = null,
    val countdownMs: Long? = null,
    val cooldownMs: Long? = null,
    val minPoseConfidence: Float? = null,
    val smoothingAlpha: Float? = null,
    val cueHysteresisRatio: Float? = null,
    val horizontalTolerance: Float? = null,
    val verticalTolerance: Float? = null,
    val scaleTolerance: Float? = null,
)

/**
 * Fully resolved auto-capture + guidance sensitivity settings. Defaults mirror the engine defaults
 * in [AutoCaptureConfig], [GuidedGuidanceConfig], and [GuidedPoseMatchConfig].
 */
data class GuidedRuntimeSettings(
    val autoCaptureEnabled: Boolean = true,
    val captureThreshold: Float = 0.78f,
    val captureExitThreshold: Float = 0.65f,
    val stabilityHoldMs: Long = 800L,
    val countdownMs: Long = 1_500L,
    val cooldownMs: Long = 3_000L,
    val minPoseConfidence: Float = 0.45f,
    val smoothingAlpha: Float = 0.35f,
    val cueHysteresisRatio: Float = 0.65f,
    val horizontalTolerance: Float = 0.07f,
    val verticalTolerance: Float = 0.07f,
    val scaleTolerance: Float = 0.18f,
) {
  init {
    require(captureThreshold.isFinite() && captureThreshold in 0f..1f) {
      "captureThreshold must be in [0,1]."
    }
    require(
        captureExitThreshold.isFinite() &&
            captureExitThreshold >= 0f &&
            captureExitThreshold <= captureThreshold,
    ) {
      "captureExitThreshold must be in [0, captureThreshold]."
    }
    require(stabilityHoldMs >= 0L) { "stabilityHoldMs must be non-negative." }
    require(countdownMs >= 0L) { "countdownMs must be non-negative." }
    require(cooldownMs >= 0L) { "cooldownMs must be non-negative." }
    require(minPoseConfidence.isFinite() && minPoseConfidence in 0f..1f) {
      "minPoseConfidence must be in [0,1]."
    }
    require(smoothingAlpha.isFinite() && smoothingAlpha in 0f..1f) {
      "smoothingAlpha must be in [0,1]."
    }
    require(cueHysteresisRatio.isFinite() && cueHysteresisRatio in 0f..1f) {
      "cueHysteresisRatio must be in [0,1]."
    }
    require(horizontalTolerance.isFinite() && horizontalTolerance > 0f) {
      "horizontalTolerance must be positive."
    }
    require(verticalTolerance.isFinite() && verticalTolerance > 0f) {
      "verticalTolerance must be positive."
    }
    require(scaleTolerance.isFinite() && scaleTolerance > 0f) {
      "scaleTolerance must be positive."
    }
  }

  fun apply(patch: GuidedRuntimeSettingsPatch): GuidedRuntimeSettings =
      copy(
          autoCaptureEnabled = patch.autoCaptureEnabled ?: autoCaptureEnabled,
          captureThreshold = patch.captureThreshold ?: captureThreshold,
          captureExitThreshold = patch.captureExitThreshold ?: captureExitThreshold,
          stabilityHoldMs = patch.stabilityHoldMs ?: stabilityHoldMs,
          countdownMs = patch.countdownMs ?: countdownMs,
          cooldownMs = patch.cooldownMs ?: cooldownMs,
          minPoseConfidence = patch.minPoseConfidence ?: minPoseConfidence,
          smoothingAlpha = patch.smoothingAlpha ?: smoothingAlpha,
          cueHysteresisRatio = patch.cueHysteresisRatio ?: cueHysteresisRatio,
          horizontalTolerance = patch.horizontalTolerance ?: horizontalTolerance,
          verticalTolerance = patch.verticalTolerance ?: verticalTolerance,
          scaleTolerance = patch.scaleTolerance ?: scaleTolerance,
      )

  fun toGuidanceConfig(): GuidedGuidanceConfig =
      GuidedGuidanceConfig(
          matchConfig =
              GuidedPoseMatchConfig(
                  horizontalTolerance = horizontalTolerance,
                  verticalTolerance = verticalTolerance,
                  scaleTolerance = scaleTolerance,
              ),
          smoothingAlpha = smoothingAlpha,
          minPoseConfidence = minPoseConfidence,
          cueHysteresisRatio = cueHysteresisRatio,
          autoCapture =
              AutoCaptureConfig(
                  enabled = autoCaptureEnabled,
                  captureThreshold = captureThreshold,
                  captureExitThreshold = captureExitThreshold,
                  stabilityHoldMs = stabilityHoldMs,
                  countdownMs = countdownMs,
                  cooldownMs = cooldownMs,
                  minPoseConfidence = minPoseConfidence,
              ),
      )
}
