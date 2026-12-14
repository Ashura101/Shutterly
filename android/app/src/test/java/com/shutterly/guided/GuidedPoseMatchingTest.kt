package com.shutterly.guided

import com.shutterly.media.NormalizedLandmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedPoseMatchingTest {

  private val fixtures = GuidedTestFixtures

  @Test
  fun `torso normalization is invariant to translation scale and in-plane rotation`() {
    val reference = GuidedPoseMath.normalize(fixtures.standardPose())
    assertNotNull(reference)
    val transformed =
        fixtures.transformPose(
            scale = 0.75f,
            offsetX = 0.06f,
            offsetY = 0.03f,
            rotationDegrees = 25f,
        )
    val live = GuidedPoseMath.normalize(transformed)
    assertNotNull(live)

    assertEquals(reference!!.points.keys, live!!.points.keys)
    for (index in GuidedPoseLandmarks.TRACKED_KEYPOINTS) {
      val expected = reference.points[index] ?: continue
      val actual = live.points[index] ?: continue
      assertEquals("x drift at landmark $index", expected.x, actual.x, 0.01f)
      assertEquals("y drift at landmark $index", expected.y, actual.y, 0.01f)
    }
  }

  @Test
  fun `normalization rejects poses missing the shoulder-hip frame`() {
    val missingHip =
        fixtures.withLandmark(
            fixtures.standardPose(),
            GuidedPoseLandmarks.LEFT_HIP,
            0.56f,
            0.60f,
            visibility = 0f,
        )
    assertNull(GuidedPoseMath.normalize(missingHip))
  }

  @Test
  fun `keypoint similarity is high for identical poses and reports arm correction hint`() {
    val referencePose = GuidedPoseMath.normalize(fixtures.standardPose())!!
    val identicalPose = GuidedPoseMath.normalize(fixtures.transformPose(scale = 0.8f))!!
    val (identicalScore, _) =
        GuidedPoseMath.keypointSimilarity(referencePose, identicalPose)
    assertTrue("expected identical pose to score near 1, got $identicalScore", identicalScore > 0.995f)

    val loweredArm =
        fixtures.withLandmark(
            fixtures.standardPose(),
            GuidedPoseLandmarks.LEFT_WRIST,
            0.68f,
            0.66f,
        )
    val livePose = GuidedPoseMath.normalize(loweredArm)!!
    val (loweredScore, distances) =
        GuidedPoseMath.keypointSimilarity(referencePose, livePose)
    assertTrue("expected lowered arm to reduce score, got $loweredScore", loweredScore < 0.98f)
    assertTrue((distances[GuidedPoseLandmarks.LEFT_WRIST] ?: 0f) > 0.35f)

    val hint =
        GuidedPoseMath.correctionHint(
            reference = referencePose,
            live = livePose,
            keypointDistances = distances,
            jointDeviations = emptyList(),
        )
    val actualHint = requireNotNull(hint)
    assertTrue(
        "expected left arm hint, got $actualHint",
        actualHint.contains("left arm", ignoreCase = true),
    )
    assertTrue("expected raise hint, got $actualHint", actualHint.contains("Raise", ignoreCase = true))
  }

  @Test
  fun `front camera mirrored observation matches the unmirrored reference pose`() {
    val observation =
        GuidedObservationComposer.compose(
            frameTimestampMs = 0L,
            rawLandmarks = fixtures.standardPose(),
            faceBounds = fixtures.FRONT_FACE_BOUNDS,
            personMask = null,
            frameWidth = 1080,
            frameHeight = 1440,
            orientation = FrameOrientation(mirrored = true),
        )
    val match =
        GuidedPoseMatcher()
            .compare(
                reference = fixtures.referenceSignature(),
                observation = observation,
            )
    assertTrue(match.hasPose)
    assertTrue(
        "expected mirrored front pose to match near 1, got ${match.overallScore}",
        match.overallScore > 0.97f,
    )
    assertEquals(1f, match.keypointScore, 0.05f)
    assertNull(match.poseCorrectionHint)
  }

  @Test
  fun `joint angle math computes angles and penalizes bent elbow against reference`() {
    val rightAngle =
        GuidedPoseMath.angleDegrees(
            NormalizedLandmark(1f, 0f),
            NormalizedLandmark(0f, 0f),
            NormalizedLandmark(0f, 1f),
        )
    assertEquals(90f, rightAngle!!, 1e-3f)

    val straightAngle =
        GuidedPoseMath.angleDegrees(
            NormalizedLandmark(1f, 0f),
            NormalizedLandmark(0f, 0f),
            NormalizedLandmark(-1f, 0f),
        )
    assertEquals(180f, straightAngle!!, 1e-3f)

    val bentElbow =
        fixtures.withLandmark(
            fixtures.standardPose(),
            GuidedPoseLandmarks.LEFT_ELBOW,
            0.64f,
            0.30f,
        )
    val deviations =
        GuidedPoseMath.jointAngleDeviations(fixtures.standardPose(), bentElbow)
    val leftElbow = deviations.firstOrNull { it.label == "left elbow" }
    assertNotNull("expected a left elbow deviation", leftElbow)
    assertTrue(leftElbow!!.deltaDegrees > 10f)
    val score = GuidedPoseMath.jointAngleScore(deviations)
    assertTrue("expected joint angle score < 1, got $score", score < 1f)

    val match =
        GuidedPoseMatcher()
            .compare(
                reference = fixtures.referenceSignature(),
                observation = fixtures.observation(landmarks = bentElbow),
            )
    assertTrue(match.hasPose)
    assertTrue(match.jointAngleScore < 1f)
    assertTrue(match.jointAngleDeviations.any { it.label == "left elbow" })
  }

  @Test
  fun `body orientation classifies front three-quarter side and back poses`() {
    val front =
        GuidedPoseMath.estimateOrientation(
            fixtures.standardPose(),
            fixtures.FRONT_FACE_BOUNDS,
        )
    assertEquals(BodyOrientation.FRONT, front.orientation)

    val threeQuarterLandmarks =
        fixtures.withLandmark(
            fixtures.withLandmark(
                fixtures.standardPose(),
                GuidedPoseLandmarks.LEFT_SHOULDER,
                0.555f,
                0.30f,
            ),
            GuidedPoseLandmarks.RIGHT_SHOULDER,
            0.445f,
            0.30f,
        )
    val threeQuarter =
        GuidedPoseMath.estimateOrientation(
            threeQuarterLandmarks,
            fixtures.FRONT_FACE_BOUNDS,
        )
    assertEquals(BodyOrientation.THREE_QUARTER, threeQuarter.orientation)

    val sideLandmarks =
        fixtures.withLandmark(
            fixtures.withLandmark(
                fixtures.standardPose(),
                GuidedPoseLandmarks.LEFT_SHOULDER,
                0.53f,
                0.30f,
            ),
            GuidedPoseLandmarks.RIGHT_SHOULDER,
            0.47f,
            0.30f,
        )
    val side = GuidedPoseMath.estimateOrientation(sideLandmarks, null)
    assertEquals(BodyOrientation.SIDE, side.orientation)

    val backLandmarks =
        fixtures.withLandmark(
            fixtures.standardPose(),
            GuidedPoseLandmarks.NOSE,
            0.5f,
            0.18f,
            visibility = 0f,
        )
    val back = GuidedPoseMath.estimateOrientation(backLandmarks, null)
    assertEquals(BodyOrientation.BACK, back.orientation)

    assertEquals(1f, GuidedPoseMath.orientationScore(BodyOrientation.FRONT, BodyOrientation.FRONT), 0f)
    assertEquals(
        0.5f,
        GuidedPoseMath.orientationScore(BodyOrientation.FRONT, BodyOrientation.THREE_QUARTER),
        0f,
    )
    assertEquals(
        0.5f,
        GuidedPoseMath.orientationScore(BodyOrientation.THREE_QUARTER, BodyOrientation.SIDE),
        0f,
    )
    assertEquals(0f, GuidedPoseMath.orientationScore(BodyOrientation.FRONT, BodyOrientation.SIDE), 0f)
    assertEquals(0f, GuidedPoseMath.orientationScore(BodyOrientation.FRONT, BodyOrientation.BACK), 0f)
  }

  @Test
  fun `framing comparison reports scale offset and distance score`() {
    val referenceBounds = GuidedCoordinateMath.boundsOf(fixtures.standardPose())!!
    val farther =
        fixtures.transformPose(scale = 0.7f, offsetX = 0.08f, offsetY = 0.0595f)
    val fartherBounds = GuidedCoordinateMath.boundsOf(farther)!!
    val closerComparison = GuidedPoseMath.compareFraming(referenceBounds, fartherBounds)
    assertTrue(closerComparison.hasFraming)
    assertEquals(0.7f, closerComparison.scaleRatio, 0.01f)
    assertEquals(0.08f, closerComparison.horizontalOffset, 0.01f)
    assertEquals(0.04f, closerComparison.verticalOffset, 0.01f)
    assertTrue(closerComparison.score < 1f)

    val match =
        GuidedPoseMatcher()
            .compare(
                reference = fixtures.referenceSignature(),
                observation = fixtures.observation(landmarks = farther),
            )
    assertTrue(match.hasPose)
    assertTrue(match.hasFraming)
    assertTrue(match.framingScore < 1f)
    assertEquals(0.7f, match.scaleRatio, 0.01f)
    assertEquals(0.08f, match.horizontalOffset, 0.01f)
  }

  @Test
  fun `matcher overall score drops for a mismatched pose and stays high for an exact match`() {
    val matcher = GuidedPoseMatcher()
    val reference = fixtures.referenceSignature()
    val identical = matcher.compare(reference, fixtures.observation())
    assertTrue(identical.hasPose)
    assertTrue("expected identical match near 1, got ${identical.overallScore}", identical.overallScore > 0.98f)
    assertNull(identical.poseCorrectionHint)

    val mismatchedLandmarks =
        fixtures.transformPose(
            landmarks =
                fixtures.withLandmark(
                    fixtures.standardPose(),
                    GuidedPoseLandmarks.RIGHT_WRIST,
                    0.32f,
                    0.30f,
                ),
            scale = 0.75f,
            offsetX = 0.06f,
        )
    val mismatched =
        matcher.compare(reference, fixtures.observation(landmarks = mismatchedLandmarks))
    assertTrue(mismatched.hasPose)
    assertTrue(mismatched.keypointScore < 0.96f)
    assertTrue(mismatched.overallScore < identical.overallScore)
    assertNotNull(mismatched.poseCorrectionHint)
  }

  @Test
  fun `matcher returns no pose when torso landmarks are not visible`() {
    val hidden =
        fixtures.withLandmark(
            fixtures.standardPose(),
            GuidedPoseLandmarks.RIGHT_HIP,
            0.44f,
            0.60f,
            visibility = 0f,
        )
    val match =
        GuidedPoseMatcher()
            .compare(
                reference = fixtures.referenceSignature(),
                observation = fixtures.observation(landmarks = hidden),
            )
    assertFalse(match.hasPose)
    assertEquals(0f, match.overallScore, 0f)
    assertNull(match.poseCorrectionHint)
  }
}
