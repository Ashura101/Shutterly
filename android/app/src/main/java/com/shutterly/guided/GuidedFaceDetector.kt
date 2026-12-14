package com.shutterly.guided

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.shutterly.media.NormalizedRect
import java.util.concurrent.TimeUnit

/** Contract for face-bound extraction so unit tests can substitute a fake. */
interface FaceBoundsDetector : AutoCloseable {
  fun detect(bitmap: Bitmap): NormalizedRect?
}

/**
 * Bundled ML Kit face detector (offline, no Play Services model download). Only the largest/most
 * central face bounding box is needed for framing guidance, so landmarks/classifications stay off
 * to keep per-frame cost low.
 */
class MlKitFaceBoundsDetector(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) : FaceBoundsDetector {

  private val detector: FaceDetector =
      FaceDetection.getClient(
          FaceDetectorOptions.Builder()
              .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
              .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
              .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
              .setMinFaceSize(DEFAULT_MIN_FACE_SIZE)
              .build(),
      )

  override fun detect(bitmap: Bitmap): NormalizedRect? {
    if (bitmap.width <= 0 || bitmap.height <= 0) return null
    val image = InputImage.fromBitmap(bitmap, 0)
    val faces =
        runCatching { Tasks.await(detector.process(image), timeoutMs, TimeUnit.MILLISECONDS) }
            .getOrNull()
            ?: return null
    val face = faces.maxByOrNull { it.boundingBox.width().toLong() * it.boundingBox.height() } ?: return null
    return faceBounds(face, bitmap.width, bitmap.height)
  }

  private fun faceBounds(face: Face, width: Int, height: Int): NormalizedRect {
    val box = face.boundingBox
    return GuidedCoordinateMath.normalizePixelRect(
        left = box.left,
        top = box.top,
        right = box.right,
        bottom = box.bottom,
        frameWidth = width,
        frameHeight = height,
    )
  }

  override fun close() {
    detector.close()
  }

  companion object {
    private const val DEFAULT_TIMEOUT_MS = 1_500L
    private const val DEFAULT_MIN_FACE_SIZE = 0.1f
  }
}
