package com.shutterly.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import com.shutterly.media.ExifMetadataPreserver
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/** Axis-aligned pixel rectangle used to center-crop a captured JPEG. */
data class AspectCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/** Result of inspecting and optionally aspect-cropping a captured JPEG file. */
data class CroppedJpegResult(
    val file: File,
    val width: Int,
    val height: Int,
    val wasCropped: Boolean,
)

/** Pure crop rectangle calculator for `4:3`, `16:9`, `1:1`, and `full` aspect ratios. */
object AspectRatioCropCalculator {
  private const val RATIO_TOLERANCE = 0.02

  fun computeCenterCropRect(
      rawWidth: Int,
      rawHeight: Int,
      targetAspectRatio: String,
  ): AspectCropRect? {
    if (rawWidth <= 0 || rawHeight <= 0) {
      return null
    }
    val desiredRatio = resolveTargetRatio(rawWidth, rawHeight, targetAspectRatio) ?: return null
    val currentRatio = rawWidth.toDouble() / rawHeight.toDouble()
    if (abs(currentRatio - desiredRatio) / desiredRatio <= RATIO_TOLERANCE) {
      return null
    }

    val cropWidth: Int
    val cropHeight: Int
    if (currentRatio > desiredRatio) {
      cropHeight = rawHeight
      cropWidth = (rawHeight * desiredRatio).roundToInt().coerceIn(1, rawWidth)
    } else {
      cropWidth = rawWidth
      cropHeight = (rawWidth / desiredRatio).roundToInt().coerceIn(1, rawHeight)
    }

    val left = ((rawWidth - cropWidth) / 2).coerceIn(0, (rawWidth - cropWidth).coerceAtLeast(0))
    val top = ((rawHeight - cropHeight) / 2).coerceIn(0, (rawHeight - cropHeight).coerceAtLeast(0))
    return AspectCropRect(left = left, top = top, width = cropWidth, height = cropHeight)
  }

  private fun resolveTargetRatio(
      rawWidth: Int,
      rawHeight: Int,
      targetAspectRatio: String,
  ): Double? {
    val isLandscape = rawWidth >= rawHeight
    return when (targetAspectRatio.trim().lowercase()) {
      CameraSessionManager.ASPECT_RATIO_1_1 -> 1.0
      CameraSessionManager.ASPECT_RATIO_4_3 -> if (isLandscape) 4.0 / 3.0 else 3.0 / 4.0
      CameraSessionManager.ASPECT_RATIO_16_9 -> if (isLandscape) 16.0 / 9.0 else 9.0 / 16.0
      else -> null
    }
  }
}

/** Crops a JPEG file on disk to a target aspect ratio while preserving EXIF metadata. */
interface JpegAspectCropper {
  fun cropToAspectRatioIfNeeded(
      sourceFile: File,
      targetAspectRatio: String,
      fallbackWidth: Int,
      fallbackHeight: Int,
  ): CroppedJpegResult
}

internal class AndroidJpegAspectCropper(
    private val exifPreserver: ExifMetadataPreserver = ExifMetadataPreserver(),
    private val jpegQuality: Int = DEFAULT_CROP_JPEG_QUALITY,
) : JpegAspectCropper {

  override fun cropToAspectRatioIfNeeded(
      sourceFile: File,
      targetAspectRatio: String,
      fallbackWidth: Int,
      fallbackHeight: Int,
  ): CroppedJpegResult {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
    val rawWidth = if (bounds.outWidth > 0) bounds.outWidth else fallbackWidth
    val rawHeight = if (bounds.outHeight > 0) bounds.outHeight else fallbackHeight

    val cropRect =
        AspectRatioCropCalculator.computeCenterCropRect(
            rawWidth = rawWidth,
            rawHeight = rawHeight,
            targetAspectRatio = targetAspectRatio,
        ) ?: return CroppedJpegResult(
            file = sourceFile,
            width = rawWidth.coerceAtLeast(0),
            height = rawHeight.coerceAtLeast(0),
            wasCropped = false,
        )

    val croppedBitmap = decodeCroppedBitmap(sourceFile, cropRect)
        ?: return CroppedJpegResult(
            file = sourceFile,
            width = rawWidth.coerceAtLeast(0),
            height = rawHeight.coerceAtLeast(0),
            wasCropped = false,
        )

    val parentDir = sourceFile.parentFile ?: throw CameraSessionException("Missing staging directory")
    val croppedFile = File(parentDir, "${sourceFile.nameWithoutExtension}_cropped.jpg")
    try {
      FileOutputStream(croppedFile).use { output ->
        croppedBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(70, 100), output)
      }
      val finalWidth = croppedBitmap.width
      val finalHeight = croppedBitmap.height
      exifPreserver.copyExif(
          sourceFile = sourceFile,
          targetFile = croppedFile,
          targetWidth = finalWidth,
          targetHeight = finalHeight,
      )
      return CroppedJpegResult(
          file = croppedFile,
          width = finalWidth,
          height = finalHeight,
          wasCropped = true,
      )
    } catch (t: Throwable) {
      croppedFile.delete()
      throw t
    } finally {
      croppedBitmap.recycle()
    }
  }

  private fun decodeCroppedBitmap(sourceFile: File, cropRect: AspectCropRect): Bitmap? {
    val regionRect =
        Rect(
            cropRect.left,
            cropRect.top,
            cropRect.left + cropRect.width,
            cropRect.top + cropRect.height,
        )
    val regionBitmap =
        try {
          val decoder =
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                sourceFile.inputStream().use { stream -> BitmapRegionDecoder.newInstance(stream) }
              } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(sourceFile.absolutePath, false)
              }
          decoder?.let {
            try {
              it.decodeRegion(regionRect, BitmapFactory.Options())
            } finally {
              it.recycle()
            }
          }
        } catch (_: Throwable) {
          null
        }
    if (regionBitmap != null) {
      return regionBitmap
    }

    val fullBitmap = BitmapFactory.decodeFile(sourceFile.absolutePath) ?: return null
    return try {
      val safeLeft = cropRect.left.coerceIn(0, (fullBitmap.width - 1).coerceAtLeast(0))
      val safeTop = cropRect.top.coerceIn(0, (fullBitmap.height - 1).coerceAtLeast(0))
      val safeWidth = cropRect.width.coerceIn(1, (fullBitmap.width - safeLeft).coerceAtLeast(1))
      val safeHeight = cropRect.height.coerceIn(1, (fullBitmap.height - safeTop).coerceAtLeast(1))
      val cropped = Bitmap.createBitmap(fullBitmap, safeLeft, safeTop, safeWidth, safeHeight)
      if (cropped !== fullBitmap) {
        fullBitmap.recycle()
      }
      cropped
    } catch (t: Throwable) {
      fullBitmap.recycle()
      throw t
    }
  }

  companion object {
    private const val DEFAULT_CROP_JPEG_QUALITY = 95
  }
}
