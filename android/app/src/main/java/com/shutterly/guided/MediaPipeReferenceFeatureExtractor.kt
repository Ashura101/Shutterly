package com.shutterly.guided

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.shutterly.media.ReferenceImageExif
import com.shutterly.media.ReferenceSignature
import java.io.File
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Offline reference analyzer backed by the bundled MediaPipe pose landmarker and ML Kit face
 * detector. Produces a display-oriented [ReferenceSignature] and, when possible, an app-managed
 * person-only cutout PNG with alpha. The user's original photo is only read.
 */
class MediaPipeReferenceFeatureExtractor(
    private val context: Context,
    private val poseConfig: GuidedPoseConfig =
        GuidedPoseConfig(segmentationEnabled = true, minPoseDetectionConfidence = 0.3f),
    private val maxDecodeDimensionPx: Int = DEFAULT_MAX_DECODE_DIMENSION_PX,
    private val poseEngineFactory: (GuidedPoseConfig) -> GuidedPoseEngine = {
      MediaPipePoseEngine.create(context, it, RunningMode.IMAGE)
    },
    private val faceDetectorFactory: () -> FaceBoundsDetector = { MlKitFaceBoundsDetector() },
) : ReferenceFeatureExtractor {

  override suspend fun extract(request: ReferenceExtractionRequest): ReferenceExtractionResult =
      withContext(Dispatchers.Default) {
        val bitmap =
            decodeUpright(request.imageFile, maxDecodeDimensionPx)
                ?: return@withContext ReferenceExtractionResult.Failed(
                    "Reference image could not be decoded.",
                )

        try {
          // MediaPipe closes the MPImage wrapping this bitmap after inference, so snapshot pixels
          // up front for the person cutout that is written afterwards.
          val sourceWidth = bitmap.width
          val sourceHeight = bitmap.height
          val sourcePixels =
              if (sourceWidth > 0 && sourceHeight > 0) {
                IntArray(sourceWidth * sourceHeight).also { pixels ->
                  bitmap.getPixels(pixels, 0, sourceWidth, 0, 0, sourceWidth, sourceHeight)
                }
              } else {
                IntArray(0)
              }
          val detection =
              runCatching { poseEngineFactory(poseConfig).use { it.detectImage(bitmap) } }
                  .getOrElse { throwable ->
                    Log.w(TAG, "Reference pose inference failed", throwable)
                    return@withContext ReferenceExtractionResult.Failed(
                        "Pose inference failed: ${throwable.message ?: throwable.javaClass.simpleName}",
                    )
                  }
                  ?: return@withContext ReferenceExtractionResult.Failed(
                      "No person pose detected in the reference photo.",
                  )

          val landmarks = detection.landmarks
          if (landmarks.isEmpty()) {
            return@withContext ReferenceExtractionResult.Failed(
                "No person pose detected in the reference photo.",
            )
          }
          if (GuidedPoseMath.normalize(landmarks) == null) {
            return@withContext ReferenceExtractionResult.Failed(
                "Reference pose is missing visible shoulders or hips. Use a full-body or waist-up " +
                    "photo where both shoulders and hips are visible.",
            )
          }

          val faceBounds =
              runCatching { faceDetectorFactory().use { it.detect(bitmap) } }.getOrNull()
          val personMaskUri =
              writePersonMask(
                  request = request,
                  sourcePixels = sourcePixels,
                  sourceWidth = sourceWidth,
                  sourceHeight = sourceHeight,
                  mask = detection.personMask,
              )
          val signature =
              ReferenceSignature(
                  landmarks = landmarks,
                  faceBounds = faceBounds,
                  bodyBounds = GuidedCoordinateMath.boundsOf(landmarks),
                  personMaskUri = personMaskUri,
                  confidence = GuidedCoordinateMath.confidenceOf(landmarks),
              )
          ReferenceExtractionResult.Extracted(signature)
        } catch (throwable: Throwable) {
          Log.w(TAG, "Reference feature extraction failed", throwable)
          ReferenceExtractionResult.Failed(
              "Reference analysis failed: ${throwable.message ?: throwable.javaClass.simpleName}",
          )
        } finally {
          if (!bitmap.isRecycled) bitmap.recycle()
        }
      }

  private fun writePersonMask(
      request: ReferenceExtractionRequest,
      sourcePixels: IntArray,
      sourceWidth: Int,
      sourceHeight: Int,
      mask: PersonMaskData?,
  ): String? {
    if (mask == null) return null
    val target =
        request.maskOutputFile
            ?: request.imageFile.parentFile?.let { File(it, MASK_FILE_NAME) }
            ?: return null
    val written =
        PersonMaskPngWriter.write(
            targetFile = target,
            sourcePixels = sourcePixels,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            maskWidth = mask.width,
            maskHeight = mask.height,
            channels = mask.channels,
            sample = mask::sample,
        )
    return if (written) target.toURI().toString() else null
  }

  /** Decodes a reference without upscaling it and applies the full EXIF orientation matrix. */
  private fun decodeUpright(sourceFile: File, maxDimensionPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    var longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / 2 >= maxDimensionPx.coerceAtLeast(1)) {
      longest /= 2
      sampleSize *= 2
    }

    val decoded =
        runCatching {
              BitmapFactory.decodeFile(
                  sourceFile.absolutePath,
                  BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                  },
              )
            }
            .getOrNull()
            ?: return null

    val matrix = ReferenceImageExif.orientedMatrix(ReferenceImageExif.readOrientation(sourceFile))
    if (matrix == null) return decoded
    return runCatching {
          Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        }
        .getOrDefault(decoded)
        .also { upright -> if (upright !== decoded) decoded.recycle() }
  }

  companion object {
    const val MASK_FILE_NAME = "person_mask.png"
    const val DEFAULT_MAX_DECODE_DIMENSION_PX = 1280
    private const val TAG = "ReferenceFeatureExtractor"
  }
}
