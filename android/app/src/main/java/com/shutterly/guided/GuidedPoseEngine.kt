package com.shutterly.guided

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import com.shutterly.media.NormalizedLandmark
import java.nio.ByteOrder

/** Inference delegate for the bundled pose landmarker. */
enum class GuidedPoseDelegate {
  CPU,
  GPU,
}

/** Tunables for the bundled MediaPipe pose landmarker. All values stay on-device. */
data class GuidedPoseConfig(
    val modelAssetPath: String = DEFAULT_MODEL_ASSET_PATH,
    val delegate: GuidedPoseDelegate = GuidedPoseDelegate.CPU,
    val numPoses: Int = 1,
    val minPoseDetectionConfidence: Float = 0.5f,
    val minPosePresenceConfidence: Float = 0.5f,
    val minTrackingConfidence: Float = 0.5f,
    /** Person-only segmentation mask; disabled for live frames unless a caller needs it. */
    val segmentationEnabled: Boolean = false,
) {
  companion object {
    const val DEFAULT_MODEL_ASSET_PATH = "models/pose_landmarker_lite.task"
  }
}

/** MediaPipe confidence mask held as plain floats so it can be persisted or summarized natively. */
class PersonMaskData(
    val width: Int,
    val height: Int,
    val channels: Int,
    val values: FloatArray,
) {
  fun sample(index: Int): Float = if (index in values.indices) values[index] else 0f
}

/** One pose inference result: normalized landmarks plus an optional person mask. */
data class GuidedPoseDetection(
    val landmarks: List<NormalizedLandmark>,
    val personMask: PersonMaskData? = null,
)

/**
 * Contract over the pose/segmentation backend so [GuidedFrameAnalyzer] and
 * `MediaPipeReferenceFeatureExtractor` stay unit-testable without MediaPipe native libraries.
 */
interface GuidedPoseEngine : AutoCloseable {
  /** Synchronous single-image inference (`RunningMode.IMAGE`). */
  fun detectImage(bitmap: Bitmap): GuidedPoseDetection?

  /** Synchronous video-frame inference tracking across frames (`RunningMode.VIDEO`). */
  fun detectVideoFrame(bitmap: Bitmap, timestampMs: Long): GuidedPoseDetection?
}

/**
 * MediaPipe Tasks Vision pose landmarker backed by the bundled
 * `assets/models/pose_landmarker_lite.task` model. No network access is required and pixel data
 * never leaves this class.
 */
class MediaPipePoseEngine private constructor(
    private val landmarker: PoseLandmarker,
    private val runningMode: RunningMode,
) : GuidedPoseEngine {

  override fun detectImage(bitmap: Bitmap): GuidedPoseDetection? {
    check(runningMode == RunningMode.IMAGE) { "Engine was created for ${runningMode.name}." }
    return detectInternal(bitmap) { image -> landmarker.detect(image) }
  }

  override fun detectVideoFrame(bitmap: Bitmap, timestampMs: Long): GuidedPoseDetection? {
    check(runningMode == RunningMode.VIDEO) { "Engine was created for ${runningMode.name}." }
    return detectInternal(bitmap) { image ->
      landmarker.detectForVideo(image, timestampMs)
    }
  }

  private inline fun detectInternal(
      bitmap: Bitmap,
      detect: (MPImage) -> PoseLandmarkerResult,
  ): GuidedPoseDetection? {
    val image = BitmapImageBuilder(bitmap).build()
    return try {
      toDetection(detect(image))
    } finally {
      image.close()
    }
  }

  private fun toDetection(result: PoseLandmarkerResult): GuidedPoseDetection? {
    val pose = result.landmarks().firstOrNull() ?: return null
    val landmarks =
        pose.map { landmark ->
          NormalizedLandmark(
              x = landmark.x(),
              y = landmark.y(),
              z = landmark.z(),
              visibility = landmark.visibility().orElse(Float.NaN).takeIf { !it.isNaN() },
          )
        }
    val maskImage = result.segmentationMasks().orElse(null)?.firstOrNull()
    val mask = maskImage?.let(::extractMask)
    return GuidedPoseDetection(landmarks = landmarks, personMask = mask)
  }

  private fun extractMask(image: MPImage): PersonMaskData? {
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return null
    val floatBuffer =
        ByteBufferExtractor.extract(image).order(ByteOrder.nativeOrder()).asFloatBuffer()
    val total = width * height
    if (total <= 0 || floatBuffer.capacity() < total) return null
    val channels = (floatBuffer.capacity() / total).coerceAtLeast(1)
    val values = FloatArray(total * channels)
    floatBuffer.get(values)
    return PersonMaskData(width = width, height = height, channels = channels, values = values)
  }

  override fun close() {
    landmarker.close()
  }

  companion object {
    fun create(context: Context, config: GuidedPoseConfig): MediaPipePoseEngine =
        create(context, config, RunningMode.VIDEO)

    fun create(
        context: Context,
        config: GuidedPoseConfig,
        runningMode: RunningMode,
    ): MediaPipePoseEngine {
      require(runningMode != RunningMode.LIVE_STREAM) {
        "Guided analysis drives the engine synchronously from the camera executor."
      }
      val baseOptions =
          BaseOptions.builder()
              .setModelAssetPath(config.modelAssetPath)
              .setDelegate(
                  when (config.delegate) {
                    GuidedPoseDelegate.CPU -> Delegate.CPU
                    GuidedPoseDelegate.GPU -> Delegate.GPU
                  },
              )
              .build()
      val options =
          PoseLandmarker.PoseLandmarkerOptions.builder()
              .setBaseOptions(baseOptions)
              .setRunningMode(runningMode)
              .setNumPoses(config.numPoses)
              .setMinPoseDetectionConfidence(config.minPoseDetectionConfidence)
              .setMinPosePresenceConfidence(config.minPosePresenceConfidence)
              .setMinTrackingConfidence(config.minTrackingConfidence)
              .setOutputSegmentationMasks(config.segmentationEnabled)
              .build()
      return MediaPipePoseEngine(PoseLandmarker.createFromOptions(context, options), runningMode)
    }
  }
}
