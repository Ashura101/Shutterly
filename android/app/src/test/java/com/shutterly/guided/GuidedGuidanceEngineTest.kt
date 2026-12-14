package com.shutterly.guided

import com.shutterly.media.NormalizedRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedGuidanceEngineTest {

  private val fixtures = GuidedTestFixtures
  private val autoDisabled = AutoCaptureConfig(enabled = false)

  private fun engine(
      config: GuidedGuidanceConfig =
          GuidedGuidanceConfig(smoothingAlpha = 1f, autoCapture = autoDisabled),
  ) = GuidedGuidanceEngine(fixtures.referenceSignature(), config)

  @Test
  fun `aligned observation produces top score centered cues and no correction hint`() {
    val update = engine().update(fixtures.observation())
    val snapshot = update.snapshot
    assertTrue("expected score near 1, got ${snapshot.overallScore}", snapshot.overallScore > 0.98f)
    assertEquals(DistanceCue.GOOD, snapshot.distanceCue)
    assertEquals(HorizontalCue.CENTERED, snapshot.horizontalCue)
    assertEquals(VerticalCue.CENTERED, snapshot.verticalCue)
    assertNull(snapshot.poseCorrectionHint)
    assertNull(snapshot.countdownSeconds)
    assertEquals(AutoCaptureState.DISABLED, snapshot.autoCaptureState)
    assertTrue(!update.autoCaptureTriggered)
  }

  @Test
  fun `framing cues report closer left and up for a smaller shifted subject`() {
    val smallerShifted =
        fixtures.transformPose(scale = 0.65f, offsetX = 0.08f, offsetY = 0.10f)
    val snapshot =
        engine().update(fixtures.observation(landmarks = smallerShifted, timestampMs = 100L)).snapshot
    assertEquals(DistanceCue.MOVE_CLOSER, snapshot.distanceCue)
    assertEquals(HorizontalCue.MOVE_LEFT, snapshot.horizontalCue)
    assertEquals(VerticalCue.MOVE_UP, snapshot.verticalCue)
    assertTrue(snapshot.overallScore < 1f)
    assertEquals(100L, snapshot.timestampMs)
  }

  @Test
  fun `framing cues report back right and down for an oversized shifted subject`() {
    val bounds = NormalizedRect(left = 0.05f, top = 0.01f, right = 0.55f, bottom = 0.96f)
    val snapshot =
        engine().update(fixtures.observation(bodyBounds = bounds)).snapshot
    assertEquals(DistanceCue.MOVE_BACK, snapshot.distanceCue)
    assertEquals(HorizontalCue.MOVE_RIGHT, snapshot.horizontalCue)
    assertEquals(VerticalCue.MOVE_DOWN, snapshot.verticalCue)
  }

  @Test
  fun `cues use hysteresis before clearing or flipping direction`() {
    val engine = engine()

    // Enter MOVE_LEFT with offset 0.08 (> tolerance 0.07).
    val moveLeft = engine.update(fixtures.observation(bodyBounds = boundsWithCenterX(0.58f))).snapshot
    assertEquals(HorizontalCue.MOVE_LEFT, moveLeft.horizontalCue)

    // Offset drops to 0.05: inside tolerance but above exit threshold (0.07 * 0.65 = 0.0455).
    val held = engine.update(fixtures.observation(bodyBounds = boundsWithCenterX(0.55f))).snapshot
    assertEquals(HorizontalCue.MOVE_LEFT, held.horizontalCue)

    // Offset drops to 0.03 (< exit) -> clears to CENTERED.
    val cleared = engine.update(fixtures.observation(bodyBounds = boundsWithCenterX(0.53f))).snapshot
    assertEquals(HorizontalCue.CENTERED, cleared.horizontalCue)

    // A small left shift inside tolerance must not flip straight to MOVE_RIGHT.
    val stillCentered =
        engine.update(fixtures.observation(bodyBounds = boundsWithCenterX(0.46f))).snapshot
    assertEquals(HorizontalCue.CENTERED, stillCentered.horizontalCue)

    val moveRight =
        engine.update(fixtures.observation(bodyBounds = boundsWithCenterX(0.42f))).snapshot
    assertEquals(HorizontalCue.MOVE_RIGHT, moveRight.horizontalCue)

    val rightHeld =
        engine.update(fixtures.observation(bodyBounds = boundsWithCenterX(0.45f))).snapshot
    assertEquals(HorizontalCue.MOVE_RIGHT, rightHeld.horizontalCue)
  }

  @Test
  fun `score and confidence use EMA smoothing across frames`() {
    val config =
        GuidedGuidanceConfig(
            smoothingAlpha = 0.5f,
            autoCapture = autoDisabled,
        )
    val engine = engine(config)
    val reference = fixtures.referenceSignature()
    val first = engine.update(fixtures.observation())
    val initialScore = first.snapshot.overallScore
    val initialConfidence = first.snapshot.confidence

    val loweredArm =
        fixtures.withLandmark(
            fixtures.standardPose(),
            GuidedPoseLandmarks.LEFT_WRIST,
            0.68f,
            0.66f,
        )
    val mismatched = fixtures.observation(landmarks = loweredArm, confidence = 0.6f)
    val rawScore =
        GuidedPoseMatcher(config.matchConfig).compare(reference, mismatched).overallScore
    val second = engine.update(mismatched).snapshot
    val expectedSmoothed = 0.5f * rawScore + 0.5f * initialScore
    assertEquals(expectedSmoothed, second.overallScore, 0.005f)
    assertTrue(second.overallScore < initialScore)
    assertTrue(second.overallScore > rawScore)
    assertTrue(second.confidence < initialConfidence)
    assertTrue(second.confidence > 0.6f)

    val third = engine.update(mismatched).snapshot
    assertTrue(third.overallScore < second.overallScore)
    assertTrue(third.overallScore > rawScore)
  }

  @Test
  fun `pose correction hint surfaces on mismatched arm and clears when aligned`() {
    val engine = engine()
    val loweredArm =
        fixtures.withLandmark(
            fixtures.standardPose(),
            GuidedPoseLandmarks.LEFT_WRIST,
            0.68f,
            0.66f,
        )
    val mismatched = engine.update(fixtures.observation(landmarks = loweredArm, timestampMs = 10L)).snapshot
    assertNotNull(mismatched.poseCorrectionHint)
    assertTrue(mismatched.poseCorrectionHint!!.contains("Raise your left arm"))

    val aligned = engine.update(fixtures.observation(timestampMs = 20L)).snapshot
    assertNull(aligned.poseCorrectionHint)
    assertEquals(HorizontalCue.CENTERED, aligned.horizontalCue)
  }

  @Test
  fun `low confidence or missing pose resets smoothing and reports unknown cues`() {
    val engine =
        GuidedGuidanceEngine(
            fixtures.referenceSignature(),
            GuidedGuidanceConfig(smoothingAlpha = 1f, autoCapture = AutoCaptureConfig()),
        )
    val aligned = engine.update(fixtures.observation(timestampMs = 0L)).snapshot
    assertTrue(aligned.overallScore > 0.98f)

    val lowConfidence =
        engine.update(fixtures.observation(timestampMs = 100L, confidence = 0.2f)).snapshot
    assertEquals(0f, lowConfidence.overallScore, 0f)
    assertEquals(DistanceCue.UNKNOWN, lowConfidence.distanceCue)
    assertEquals(HorizontalCue.UNKNOWN, lowConfidence.horizontalCue)
    assertEquals(VerticalCue.UNKNOWN, lowConfidence.verticalCue)
    assertEquals(AutoCaptureState.SEARCHING, lowConfidence.autoCaptureState)
    assertEquals(0.2f, lowConfidence.confidence, 1e-6f)

    val hiddenHip =
        fixtures.withLandmark(
            fixtures.standardPose(),
            GuidedPoseLandmarks.LEFT_HIP,
            0.56f,
            0.60f,
            visibility = 0f,
        )
    val noPose = engine.update(fixtures.observation(landmarks = hiddenHip, timestampMs = 200L)).snapshot
    assertEquals(0f, noPose.overallScore, 0f)
    assertEquals(HorizontalCue.UNKNOWN, noPose.horizontalCue)
    assertEquals(AutoCaptureState.SEARCHING, noPose.autoCaptureState)
  }

  @Test
  fun `waist-up frames with occluded legs remain valid when core landmarks are confident`() {
    val waistUp =
        fixtures.standardPose().mapIndexed { index, landmark ->
          if (index in 17..22 || index in 25..32) {
            landmark.copy(visibility = 0f)
          } else {
            landmark
          }
        }
    val reference = fixtures.referenceSignature(landmarks = waistUp)
    val observation = fixtures.observation(landmarks = waistUp, timestampMs = 50L)
    assertEquals(1f, observation.confidence, 1e-6f)
    val waistUpEngine =
        GuidedGuidanceEngine(
            reference,
            GuidedGuidanceConfig(smoothingAlpha = 1f, autoCapture = autoDisabled),
        )

    val snapshot = waistUpEngine.update(observation).snapshot
    assertTrue("expected high waist-up score, got ${snapshot.overallScore}", snapshot.overallScore > 0.95f)
    assertEquals(HorizontalCue.CENTERED, snapshot.horizontalCue)
    assertEquals(VerticalCue.CENTERED, snapshot.verticalCue)
    assertTrue(snapshot.confidence >= 0.95f)
  }

  private fun boundsWithCenterX(centerX: Float): NormalizedRect {
    val halfWidth = 0.18f
    return NormalizedRect(
        left = centerX - halfWidth,
        top = 0.18f,
        right = centerX + halfWidth,
        bottom = 0.95f,
    )
  }
}
