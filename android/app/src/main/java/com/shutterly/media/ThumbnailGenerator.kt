package com.shutterly.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Generates compact orientation-corrected JPEG thumbnails for the camera HUD. */
interface ThumbnailGenerator {
  suspend fun generateJpegThumbnail(
      sourceFile: File,
      displayName: String,
      orientation: Int,
  ): ThumbnailResult?
}

/** Platform bitmap decode/transform/encode abstraction for JVM testing. */
interface ThumbnailBitmapProcessor {
  fun createThumbnailFile(
      sourceFile: File,
      targetFile: File,
      orientation: Int,
      maxDimensionPx: Int,
      jpegQuality: Int,
  ): Pair<Int, Int>?
}

internal object AndroidThumbnailBitmapProcessor : ThumbnailBitmapProcessor {
  override fun createThumbnailFile(
      sourceFile: File,
      targetFile: File,
      orientation: Int,
      maxDimensionPx: Int,
      jpegQuality: Int,
  ): Pair<Int, Int>? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
      return null
    }

    val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts) ?: return null

    val oriented =
        try {
          applyOrientationAndScale(decoded, orientation, maxDimensionPx)
        } finally {
          // Recycled below only when a new bitmap instance is produced
        }

    return try {
      targetFile.parentFile?.mkdirs()
      FileOutputStream(targetFile).use { output ->
        oriented.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(50, 100), output)
      }
      oriented.width to oriented.height
    } finally {
      if (oriented !== decoded) {
        oriented.recycle()
      }
      decoded.recycle()
    }
  }

  private fun applyOrientationAndScale(
      bitmap: Bitmap,
      orientation: Int,
      maxDimensionPx: Int,
  ): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.postRotate(90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.postRotate(270f)
        matrix.postScale(-1f, 1f)
      }
    }

    val swapsAxes =
        orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
    val orientedW = if (swapsAxes) bitmap.height else bitmap.width
    val orientedH = if (swapsAxes) bitmap.width else bitmap.height
    val longest = max(orientedW, orientedH)
    if (longest > maxDimensionPx && maxDimensionPx > 0) {
      val scale = maxDimensionPx.toFloat() / longest.toFloat()
      matrix.postScale(scale, scale)
    }

    if (matrix.isIdentity) {
      return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
  }

  private fun computeInSampleSize(width: Int, height: Int, maxDimensionPx: Int): Int {
    if (maxDimensionPx <= 0) return 1
    var inSampleSize = 1
    val targetDouble = maxDimensionPx * 2
    while (width / (inSampleSize * 2) >= targetDouble &&
        height / (inSampleSize * 2) >= targetDouble) {
      inSampleSize *= 2
    }
    return inSampleSize.coerceAtLeast(1)
  }
}

/**
 * Generates and caches bounded JPEG thumbnails under [thumbnailsDir] (`cacheDir/thumbnails`),
 * returning `file://` URIs ready for React Native `<Image />` rendering in the camera HUD.
 */
class FileThumbnailGenerator(
    private val thumbnailsDir: File,
    private val maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
    private val jpegQuality: Int = DEFAULT_JPEG_QUALITY,
    private val maxCachedThumbnails: Int = DEFAULT_MAX_CACHED_THUMBNAILS,
    private val bitmapProcessor: ThumbnailBitmapProcessor = AndroidThumbnailBitmapProcessor,
) : ThumbnailGenerator {

  override suspend fun generateJpegThumbnail(
      sourceFile: File,
      displayName: String,
      orientation: Int,
  ): ThumbnailResult? {
    val sanitizedBase =
        displayName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank {
          "thumb"
        }
    val targetFile = File(thumbnailsDir, "${sanitizedBase}_thumb.jpg")
    val dimensions =
        bitmapProcessor.createThumbnailFile(
            sourceFile = sourceFile,
            targetFile = targetFile,
            orientation = orientation,
            maxDimensionPx = maxDimensionPx,
            jpegQuality = jpegQuality,
        ) ?: return null

    pruneOldThumbnailsIfNeeded()
    val sizeBytes = if (targetFile.exists()) targetFile.length() else 0L
    return ThumbnailResult(
        uri = targetFile.toURI().toString(),
        width = dimensions.first.coerceAtLeast(0),
        height = dimensions.second.coerceAtLeast(0),
        fileSizeBytes = sizeBytes,
    )
  }

  private fun pruneOldThumbnailsIfNeeded() {
    val files =
        thumbnailsDir.listFiles { file -> file.isFile && file.name.endsWith("_thumb.jpg") }
            ?: return
    if (files.size <= maxCachedThumbnails) {
      return
    }
    files
        .sortedBy { it.lastModified() }
        .take((files.size - maxCachedThumbnails).coerceAtLeast(0))
        .forEach { stale -> stale.delete() }
  }

  companion object {
    const val DEFAULT_MAX_DIMENSION_PX = 360
    const val DEFAULT_JPEG_QUALITY = 85
    const val DEFAULT_MAX_CACHED_THUMBNAILS = 40

    fun computeTargetDimensions(
        width: Int,
        height: Int,
        maxDimensionPx: Int,
    ): Pair<Int, Int> {
      if (width <= 0 || height <= 0 || maxDimensionPx <= 0) {
        return 0 to 0
      }
      val longest = max(width, height)
      if (longest <= maxDimensionPx) {
        return width to height
      }
      val scale = maxDimensionPx.toDouble() / longest.toDouble()
      return (width * scale).roundToInt().coerceAtLeast(1) to
          (height * scale).roundToInt().coerceAtLeast(1)
    }
  }
}
