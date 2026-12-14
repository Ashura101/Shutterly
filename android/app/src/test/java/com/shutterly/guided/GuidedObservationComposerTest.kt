package com.shutterly.guided

import com.shutterly.media.NormalizedLandmark
import com.shutterly.media.NormalizedRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedObservationComposerTest {

  private fun landmark(x: Float, y: Float, visibility: Float = 1f) =
      NormalizedLandmark(x = x, y = y, visibility = visibility)

  private val maskSummary =
      PersonMaskSummary(
          width = 8,
          height = 8,
          coverage = 0.25f,
          bounds = NormalizedRect(left = 0.1f, top = 0.2f, right = 0.3f, bottom = 0.4f),
          threshold = PersonMaskSummary.DEFAULT_THRESHOLD,
      )

  @Test
  fun `rear camera composition keeps display coordinates and derives body bounds`() {
    val landmarks =
        listOf(landmark(0.2f, 0.4f, 0.9f), landmark(0.6f, 0.8f, 0.7f))

    val observation =
        GuidedObservationComposer.compose(
            frameTimestampMs = 1_234L,
            rawLandmarks = landmarks,
            faceBounds = NormalizedRect(0.25f, 0.25f, 0.35f, 0.35f),
            personMask = maskSummary,
            frameWidth = 1280,
            frameHeight = 720,
            orientation = FrameOrientation(rotationDegrees = 0, mirrored = false),
        )

    assertEquals(1_234L, observation.frameTimestampMs)
    assertEquals(1280, observation.frameWidth)
    assertEquals(720, observation.frameHeight)
    assertFalse(observation.mirrored)
    assertEquals(0.2f, observation.landmarks[0].x, 1e-6f)
    assertEquals(0.6f, observation.landmarks[1].x, 1e-6f)
    assertEquals(0.2f, observation.bodyBounds!!.left, 1e-6f)
    assertEquals(0.8f, observation.bodyBounds!!.bottom, 1e-6f)
    assertEquals(0.25f, observation.faceBounds!!.left, 1e-6f)
    assertEquals(0.8f, observation.confidence, 1e-6f)
    assertEquals(0.1f, observation.personMask!!.bounds!!.left, 1e-6f)
  }

  @Test
  fun `front camera composition mirrors landmarks, faces, and mask bounds`() {
    val landmarks = listOf(landmark(0.1f, 0.2f), landmark(0.3f, 0.6f))

    val observation =
        GuidedObservationComposer.compose(
            frameTimestampMs = 9L,
            rawLandmarks = landmarks,
            faceBounds = NormalizedRect(0.1f, 0.2f, 0.3f, 0.4f),
            personMask = maskSummary,
            frameWidth = 720,
            frameHeight = 1280,
            orientation = FrameOrientation(rotationDegrees = 0, mirrored = true),
        )

    assertTrue(observation.mirrored)
    assertEquals(0.9f, observation.landmarks[0].x, 1e-6f)
    assertEquals(0.7f, observation.landmarks[1].x, 1e-6f)
    assertEquals(0.7f, observation.bodyBounds!!.left, 1e-6f)
    assertEquals(0.9f, observation.bodyBounds!!.right, 1e-6f)
    assertEquals(0.7f, observation.faceBounds!!.left, 1e-6f)
    assertEquals(0.9f, observation.faceBounds!!.right, 1e-6f)
    assertEquals(0.7f, observation.personMask!!.bounds!!.left, 1e-6f)
    assertEquals(0.9f, observation.personMask!!.bounds!!.right, 1e-6f)
  }

  @Test
  fun `front camera composition swaps left and right landmarks for matching`() {
    val raw = GuidedTestFixtures.standardPose()
    val observation =
        GuidedObservationComposer.compose(
            frameTimestampMs = 12L,
            rawLandmarks = raw,
            faceBounds = GuidedTestFixtures.FRONT_FACE_BOUNDS,
            personMask = null,
            frameWidth = 1080,
            frameHeight = 1440,
            orientation = FrameOrientation(mirrored = true),
        )

    assertEquals(
        1f - raw[GuidedPoseLandmarks.RIGHT_WRIST].x,
        observation.landmarks[GuidedPoseLandmarks.LEFT_WRIST].x,
        1e-6f,
    )
    assertEquals(
        1f - raw[GuidedPoseLandmarks.LEFT_WRIST].x,
        observation.landmarks[GuidedPoseLandmarks.RIGHT_WRIST].x,
        1e-6f,
    )
    assertEquals(
        raw[GuidedPoseLandmarks.RIGHT_WRIST].visibility,
        observation.landmarks[GuidedPoseLandmarks.LEFT_WRIST].visibility,
    )
  }

  @Test
  fun `empty detections produce a frameless observation without bounds`() {
    val observation =
        GuidedObservationComposer.compose(
            frameTimestampMs = 5L,
            rawLandmarks = emptyList(),
            faceBounds = null,
            personMask = null,
            frameWidth = 640,
            frameHeight = 480,
            orientation = FrameOrientation(),
        )

    assertTrue(observation.landmarks.isEmpty())
    assertNull(observation.bodyBounds)
    assertNull(observation.faceBounds)
    assertNull(observation.personMask)
    assertEquals(0f, observation.confidence, 1e-6f)
  }

  @Test
  fun `mask without bounds stays unpositioned after orientation`() {
    val emptyMask =
        PersonMaskSummary(
            width = 4,
            height = 4,
            coverage = 0f,
            bounds = null,
            threshold = PersonMaskSummary.DEFAULT_THRESHOLD,
        )

    val observation =
        GuidedObservationComposer.compose(
            frameTimestampMs = 0L,
            rawLandmarks = listOf(landmark(0.5f, 0.5f)),
            faceBounds = null,
            personMask = emptyMask,
            frameWidth = 4,
            frameHeight = 4,
            orientation = FrameOrientation(rotationDegrees = 90, mirrored = true),
        )

    assertNull(observation.personMask!!.bounds)
    assertEquals(0f, observation.personMask!!.coverage, 1e-6f)
  }
}
