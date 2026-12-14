package com.shutterly.guided

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedRuntimeSettingsTest {

  @Test
  fun `defaults match engine defaults and convert into guidance config`() {
    val settings = GuidedRuntimeSettings()
    val config = settings.toGuidanceConfig()

    assertTrue(config.autoCapture.enabled)
    assertEquals(0.78f, config.autoCapture.captureThreshold)
    assertEquals(0.65f, config.autoCapture.captureExitThreshold)
    assertEquals(800L, config.autoCapture.stabilityHoldMs)
    assertEquals(1_500L, config.autoCapture.countdownMs)
    assertEquals(3_000L, config.autoCapture.cooldownMs)
    assertEquals(0.45f, config.autoCapture.minPoseConfidence)
    assertEquals(0.45f, config.minPoseConfidence)
    assertEquals(0.35f, config.smoothingAlpha)
    assertEquals(0.65f, config.cueHysteresisRatio)
    assertEquals(0.07f, config.matchConfig.horizontalTolerance)
    assertEquals(0.07f, config.matchConfig.verticalTolerance)
    assertEquals(0.18f, config.matchConfig.scaleTolerance)
  }

  @Test
  fun `apply patches only provided fields and validates ranges`() {
    val updated =
        GuidedRuntimeSettings().apply(
            GuidedRuntimeSettingsPatch(
                autoCaptureEnabled = false,
                captureThreshold = 0.82f,
                captureExitThreshold = 0.7f,
                countdownMs = 500L,
                smoothingAlpha = 0.5f,
                scaleTolerance = 0.25f,
            ),
        )

    assertFalse(updated.autoCaptureEnabled)
    assertEquals(0.82f, updated.captureThreshold)
    assertEquals(0.7f, updated.captureExitThreshold)
    assertEquals(500L, updated.countdownMs)
    assertEquals(0.5f, updated.smoothingAlpha)
    assertEquals(0.25f, updated.scaleTolerance)
    assertEquals(800L, updated.stabilityHoldMs)
    assertEquals(0.07f, updated.horizontalTolerance)
    assertFalse(updated.toGuidanceConfig().autoCapture.enabled)

    val invalid =
        listOf(
            GuidedRuntimeSettingsPatch(captureThreshold = 1.2f),
            GuidedRuntimeSettingsPatch(captureThreshold = Float.NaN),
            GuidedRuntimeSettingsPatch(captureExitThreshold = 0.9f),
            GuidedRuntimeSettingsPatch(captureExitThreshold = -0.1f),
            GuidedRuntimeSettingsPatch(stabilityHoldMs = -1L),
            GuidedRuntimeSettingsPatch(countdownMs = -1L),
            GuidedRuntimeSettingsPatch(cooldownMs = -1L),
            GuidedRuntimeSettingsPatch(minPoseConfidence = 2f),
            GuidedRuntimeSettingsPatch(smoothingAlpha = -0.2f),
            GuidedRuntimeSettingsPatch(cueHysteresisRatio = 1.5f),
            GuidedRuntimeSettingsPatch(horizontalTolerance = 0f),
            GuidedRuntimeSettingsPatch(verticalTolerance = Float.POSITIVE_INFINITY),
            GuidedRuntimeSettingsPatch(scaleTolerance = -1f),
        )
    invalid.forEach { patch ->
      val error = runCatching { GuidedRuntimeSettings().apply(patch) }.exceptionOrNull()
      assertTrue("Expected rejection for $patch, got $error", error is IllegalArgumentException)
    }
  }
}
