package com.shutterly.guided

import com.shutterly.media.NormalizedLandmark
import com.shutterly.media.NormalizedRect
import com.shutterly.media.ReferenceSignature
import kotlin.math.cos
import kotlin.math.sin

/** Shared deterministic pose fixtures for guided JVM tests. */
object GuidedTestFixtures {

  val FRONT_FACE_BOUNDS = NormalizedRect(0.45f, 0.10f, 0.55f, 0.22f)

  /** A centered, front-facing standing pose with all tracked BlazePose landmarks visible. */
  fun standardPose(): List<NormalizedLandmark> {
    val base =
        List(33) { NormalizedLandmark(x = 0.5f, y = 0.5f, visibility = 1f) }.toMutableList()
    fun set(index: Int, x: Float, y: Float, visibility: Float = 1f) {
      base[index] = NormalizedLandmark(x = x, y = y, visibility = visibility)
    }
    set(GuidedPoseLandmarks.NOSE, 0.50f, 0.18f)
    set(GuidedPoseLandmarks.LEFT_SHOULDER, 0.58f, 0.30f)
    set(GuidedPoseLandmarks.RIGHT_SHOULDER, 0.42f, 0.30f)
    set(GuidedPoseLandmarks.LEFT_ELBOW, 0.64f, 0.42f)
    set(GuidedPoseLandmarks.RIGHT_ELBOW, 0.36f, 0.42f)
    set(GuidedPoseLandmarks.LEFT_WRIST, 0.68f, 0.54f)
    set(GuidedPoseLandmarks.RIGHT_WRIST, 0.32f, 0.54f)
    set(GuidedPoseLandmarks.LEFT_HIP, 0.56f, 0.60f)
    set(GuidedPoseLandmarks.RIGHT_HIP, 0.44f, 0.60f)
    set(GuidedPoseLandmarks.LEFT_KNEE, 0.55f, 0.78f)
    set(GuidedPoseLandmarks.RIGHT_KNEE, 0.45f, 0.78f)
    set(GuidedPoseLandmarks.LEFT_ANKLE, 0.55f, 0.95f)
    set(GuidedPoseLandmarks.RIGHT_ANKLE, 0.45f, 0.95f)
    return base
  }

  fun transformPose(
      landmarks: List<NormalizedLandmark> = standardPose(),
      scale: Float = 1f,
      offsetX: Float = 0f,
      offsetY: Float = 0f,
      rotationDegrees: Float = 0f,
  ): List<NormalizedLandmark> {
    val centerX = 0.5f
    val centerY = 0.5f
    val radians = Math.toRadians(rotationDegrees.toDouble())
    val cosine = cos(radians).toFloat()
    val sine = sin(radians).toFloat()
    return landmarks.map { landmark ->
      val dx = landmark.x - centerX
      val dy = landmark.y - centerY
      val rotatedX = dx * cosine - dy * sine
      val rotatedY = dx * sine + dy * cosine
      landmark.copy(
          x = offsetX + centerX + scale * rotatedX,
          y = offsetY + centerY + scale * rotatedY,
      )
    }
  }

  fun withLandmark(
      landmarks: List<NormalizedLandmark>,
      index: Int,
      x: Float,
      y: Float,
      visibility: Float = landmarks.getOrNull(index)?.visibility ?: 1f,
  ): List<NormalizedLandmark> =
      landmarks.mapIndexed { currentIndex, landmark ->
        if (currentIndex == index) {
          landmark.copy(x = x, y = y, visibility = visibility)
        } else {
          landmark
        }
      }

  fun referenceSignature(
      landmarks: List<NormalizedLandmark> = standardPose(),
      faceBounds: NormalizedRect? = FRONT_FACE_BOUNDS,
      bodyBounds: NormalizedRect? = GuidedCoordinateMath.boundsOf(landmarks),
  ): ReferenceSignature =
      ReferenceSignature(
          landmarks = landmarks,
          faceBounds = faceBounds,
          bodyBounds = bodyBounds,
          confidence = GuidedCoordinateMath.confidenceOf(landmarks),
      )

  fun observation(
      landmarks: List<NormalizedLandmark> = standardPose(),
      timestampMs: Long = 0L,
      faceBounds: NormalizedRect? = FRONT_FACE_BOUNDS,
      bodyBounds: NormalizedRect? = GuidedCoordinateMath.boundsOf(landmarks),
      confidence: Float = GuidedCoordinateMath.confidenceOf(landmarks),
  ): GuidedFrameObservation =
      GuidedFrameObservation(
          frameTimestampMs = timestampMs,
          landmarks = landmarks,
          bodyBounds = bodyBounds,
          faceBounds = faceBounds,
          personMask = null,
          confidence = confidence,
          frameWidth = 1080,
          frameHeight = 1440,
          rotationDegrees = 0,
          mirrored = false,
      )
}
