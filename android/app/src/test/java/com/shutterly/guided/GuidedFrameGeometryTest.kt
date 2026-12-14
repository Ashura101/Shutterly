package com.shutterly.guided

import com.shutterly.media.NormalizedLandmark
import com.shutterly.media.NormalizedRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedFrameGeometryTest {

  private fun landmark(x: Float, y: Float, visibility: Float? = 1f) =
      NormalizedLandmark(x = x, y = y, visibility = visibility)

  @Test
  fun `quarter turn normalization handles negative and wrapped angles`() {
    assertEquals(0, GuidedCoordinateMath.normalizeQuarterTurn(0))
    assertEquals(90, GuidedCoordinateMath.normalizeQuarterTurn(90))
    assertEquals(180, GuidedCoordinateMath.normalizeQuarterTurn(-180))
    assertEquals(270, GuidedCoordinateMath.normalizeQuarterTurn(-90))
    assertEquals(90, GuidedCoordinateMath.normalizeQuarterTurn(450))
    assertEquals(0, GuidedCoordinateMath.normalizeQuarterTurn(44))
  }

  @Test
  fun `rotation maps normalized points clockwise and preserves bounds`() {
    val source = 0.2f to 0.3f

    assertEquals(0.7f, GuidedCoordinateMath.rotatePoint(source.first, source.second, 90).first, 1e-6f)
    assertEquals(0.2f, GuidedCoordinateMath.rotatePoint(source.first, source.second, 90).second, 1e-6f)
    assertEquals(0.8f, GuidedCoordinateMath.rotatePoint(source.first, source.second, 180).first, 1e-6f)
    assertEquals(0.7f, GuidedCoordinateMath.rotatePoint(source.first, source.second, 180).second, 1e-6f)
    assertEquals(0.3f, GuidedCoordinateMath.rotatePoint(source.first, source.second, 270).first, 1e-6f)
    assertEquals(0.8f, GuidedCoordinateMath.rotatePoint(source.first, source.second, 270).second, 1e-6f)
  }

  @Test
  fun `front camera mirroring flips x after rotation`() {
    val orientation = FrameOrientation(rotationDegrees = 90, mirrored = true)
    val (x, y) = GuidedCoordinateMath.transformPoint(0.2f, 0.3f, orientation)

    assertEquals(0.3f, x, 1e-6f)
    assertEquals(0.2f, y, 1e-6f)

    val points =
        GuidedCoordinateMath.transformLandmarks(
            listOf(landmark(0f, 0f), landmark(1f, 1f)),
            FrameOrientation(mirrored = true),
        )
    assertEquals(1f, points[0].x, 1e-6f)
    assertEquals(0f, points[1].x, 1e-6f)
    assertEquals(1f, points[1].visibility!!, 1e-6f)
  }

  @Test
  fun `front camera mirroring swaps left and right landmark semantics`() {
    val source = GuidedTestFixtures.standardPose()
    val mirrored =
        GuidedCoordinateMath.transformLandmarks(
            source,
            FrameOrientation(mirrored = true),
        )

    val expectedLeftWristX = 1f - source[GuidedPoseLandmarks.RIGHT_WRIST].x
    val expectedRightWristX = 1f - source[GuidedPoseLandmarks.LEFT_WRIST].x
    assertEquals(expectedLeftWristX, mirrored[GuidedPoseLandmarks.LEFT_WRIST].x, 1e-6f)
    assertEquals(expectedRightWristX, mirrored[GuidedPoseLandmarks.RIGHT_WRIST].x, 1e-6f)
    assertEquals(
        1f - source[GuidedPoseLandmarks.RIGHT_SHOULDER].x,
        mirrored[GuidedPoseLandmarks.LEFT_SHOULDER].x,
        1e-6f,
    )
    assertEquals(
        1f - source[GuidedPoseLandmarks.LEFT_HIP].x,
        mirrored[GuidedPoseLandmarks.RIGHT_HIP].x,
        1e-6f,
    )
    assertEquals(0.5f, mirrored[GuidedPoseLandmarks.NOSE].x, 1e-6f)
  }

  @Test
  fun `core confidence ignores occluded lower body and fingers on 33-point poses`() {
    val pose =
        GuidedTestFixtures.standardPose().mapIndexed { index, landmark ->
          if (index in 17..22 || index in 25..32) {
            landmark.copy(visibility = 0f)
          } else {
            landmark
          }
        }
    assertEquals(1f, GuidedCoordinateMath.confidenceOf(pose), 1e-6f)

    val halfConfidentCore =
        GuidedTestFixtures.standardPose().mapIndexed { index, landmark ->
          when (index) {
            GuidedPoseLandmarks.LEFT_SHOULDER -> landmark.copy(visibility = 0.6f)
            GuidedPoseLandmarks.RIGHT_SHOULDER -> landmark.copy(visibility = 0.6f)
            in 17..22, in 25..32 -> landmark.copy(visibility = 0f)
            else -> landmark
          }
        }
    val expected = (7 * 1f + 2 * 0.6f) / 9f
    assertEquals(expected, GuidedCoordinateMath.confidenceOf(halfConfidentCore), 1e-4f)
  }

  @Test
  fun `rectangles rotate and mirror without going outside normalized space`() {
    val rect = NormalizedRect(left = 0.1f, top = 0.2f, right = 0.3f, bottom = 0.4f)

    val rotated = GuidedCoordinateMath.transformRect(rect, FrameOrientation(rotationDegrees = 90))
    assertEquals(0.6f, rotated.left, 1e-6f)
    assertEquals(0.1f, rotated.top, 1e-6f)
    assertEquals(0.8f, rotated.right, 1e-6f)
    assertEquals(0.3f, rotated.bottom, 1e-6f)

    val mirrored = GuidedCoordinateMath.transformRect(rect, FrameOrientation(mirrored = true))
    assertEquals(0.7f, mirrored.left, 1e-6f)
    assertEquals(0.2f, mirrored.top, 1e-6f)
    assertEquals(0.9f, mirrored.right, 1e-6f)
    assertEquals(0.4f, mirrored.bottom, 1e-6f)
  }

  @Test
  fun `bounds only include visible finite landmarks and confidence averages visibility`() {
    val landmarks =
        listOf(
            landmark(0.2f, 0.3f, visibility = 0.9f),
            landmark(0.6f, 0.7f, visibility = 0.8f),
            landmark(0.95f, 0.95f, visibility = 0.1f),
            landmark(Float.NaN, 0.5f, visibility = 0.99f),
        )

    val bounds = GuidedCoordinateMath.boundsOf(landmarks)!!
    assertEquals(0.2f, bounds.left, 1e-6f)
    assertEquals(0.3f, bounds.top, 1e-6f)
    assertEquals(0.6f, bounds.right, 1e-6f)
    assertEquals(0.7f, bounds.bottom, 1e-6f)

    assertEquals((0.9f + 0.8f + 0.1f + 0.99f) / 4f, GuidedCoordinateMath.confidenceOf(landmarks), 1e-6f)
    assertNull(GuidedCoordinateMath.boundsOf(emptyList()))
  }

  @Test
  fun `pixel rectangles normalize and clamp to the frame`() {
    val rect =
        GuidedCoordinateMath.normalizePixelRect(
            left = 100,
            top = 50,
            right = 300,
            bottom = 250,
            frameWidth = 400,
            frameHeight = 500,
        )

    assertEquals(0.25f, rect.left, 1e-6f)
    assertEquals(0.1f, rect.top, 1e-6f)
    assertEquals(0.75f, rect.right, 1e-6f)
    assertEquals(0.5f, rect.bottom, 1e-6f)

    val clamped =
        GuidedCoordinateMath.normalizePixelRect(-20, -10, 900, 900, frameWidth = 400, frameHeight = 500)
    assertEquals(0f, clamped.left, 1e-6f)
    assertEquals(0f, clamped.top, 1e-6f)
    assertEquals(1f, clamped.right, 1e-6f)
    assertEquals(1f, clamped.bottom, 1e-6f)
  }

  @Test
  fun `frame orientation derives mirroring from lens facing`() {
    val front = FrameOrientation.of(rotationDegrees = -90, lensFacing = "front")
    assertEquals(270, front.rotationDegrees)
    assertTrue(front.mirrored)

    val back = FrameOrientation.of(rotationDegrees = 90, lensFacing = "BACK")
    assertEquals(90, back.rotationDegrees)
    assertFalse(back.mirrored)
  }
}
