package com.shutterly.guided

import android.graphics.Bitmap
import com.shutterly.media.NormalizedRect
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Compact summary of a person segmentation mask; raw mask pixels never leave Kotlin. */
data class PersonMaskSummary(
    val width: Int,
    val height: Int,
    val coverage: Float,
    val bounds: NormalizedRect?,
    val threshold: Float,
) {
  companion object {
    const val DEFAULT_THRESHOLD = 0.5f
    val EMPTY = PersonMaskSummary(0, 0, 0f, null, DEFAULT_THRESHOLD)
  }
}

/**
 * Pure mask summarizer. The mask is a single-channel float field in `[0,1]` (MediaPipe returns
 * `width * height * channels` floats); pixels at or above [threshold] count as person.
 */
object PersonMaskSummarizer {

  fun summarize(
      width: Int,
      height: Int,
      channels: Int,
      threshold: Float = PersonMaskSummary.DEFAULT_THRESHOLD,
      sample: (Int) -> Float,
  ): PersonMaskSummary {
    if (width <= 0 || height <= 0 || channels <= 0) return PersonMaskSummary.EMPTY
    val total = width.toLong() * height.toLong()
    var selected = 0L
    var minX = width
    var minY = height
    var maxX = -1
    var maxY = -1
    for (y in 0 until height) {
      val rowBase = y * width * channels
      for (x in 0 until width) {
        val value = sample(rowBase + x * channels)
        if (value.isFinite() && value >= threshold) {
          selected += 1
          if (x < minX) minX = x
          if (x > maxX) maxX = x
          if (y < minY) minY = y
          if (y > maxY) maxY = y
        }
      }
    }
    if (selected == 0L) {
      return PersonMaskSummary(
          width = width,
          height = height,
          coverage = 0f,
          bounds = null,
          threshold = threshold,
      )
    }
    return PersonMaskSummary(
        width = width,
        height = height,
        coverage = (selected.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f),
        bounds =
            NormalizedRect(
                left = minX.toFloat() / width.toFloat(),
                top = minY.toFloat() / height.toFloat(),
                right = (maxX + 1).toFloat() / width.toFloat(),
                bottom = (maxY + 1).toFloat() / height.toFloat(),
            ),
        threshold = threshold,
    )
  }
}

/**
 * Writes a person-only cutout PNG with alpha from a MediaPipe confidence mask. RGB stays the
 * reference photo's original pixels (so hand placement, clothing, and pose details remain visible);
 * alpha carries the mask confidence and removes the background. Files live in app-managed
 * reference storage and never replace the user's original photo.
 */
object PersonMaskPngWriter {

  /**
   * Composites source pixels with the mask into ARGB cutout pixels. Mask dimensions may differ
   * from the source bitmap; each source pixel samples the nearest mask texel by normalized
   * position so EXIF-oriented/scaled decodes still line up with the person mask.
   */
  fun compositeCutoutPixels(
      sourcePixels: IntArray,
      sourceWidth: Int,
      sourceHeight: Int,
      maskWidth: Int,
      maskHeight: Int,
      channels: Int,
      sample: (Int) -> Float,
  ): IntArray {
    if (sourceWidth <= 0 || sourceHeight <= 0 || maskWidth <= 0 || maskHeight <= 0 || channels <= 0) {
      return IntArray(0)
    }
    require(sourcePixels.size >= sourceWidth * sourceHeight) {
      "sourcePixels must contain sourceWidth * sourceHeight ARGB values."
    }
    val output = IntArray(sourceWidth * sourceHeight)
    for (y in 0 until sourceHeight) {
      val maskY = (((y + 0.5f) * maskHeight) / sourceHeight).toInt().coerceIn(0, maskHeight - 1)
      val maskRowBase = maskY * maskWidth * channels
      for (x in 0 until sourceWidth) {
        val maskX = (((x + 0.5f) * maskWidth) / sourceWidth).toInt().coerceIn(0, maskWidth - 1)
        val rawConfidence = sample(maskRowBase + maskX * channels)
        val confidence = if (rawConfidence.isFinite()) rawConfidence.coerceIn(0f, 1f) else 0f
        val source = sourcePixels[y * sourceWidth + x]
        val sourceAlpha = (source ushr 24) and 0xFF
        val alpha = ((confidence * sourceAlpha.toFloat()).toInt()).coerceIn(0, 255)
        output[y * sourceWidth + x] = (alpha shl 24) or (source and RGB_MASK)
      }
    }
    return output
  }

  fun write(
      targetFile: File,
      sourcePixels: IntArray,
      sourceWidth: Int,
      sourceHeight: Int,
      maskWidth: Int,
      maskHeight: Int,
      channels: Int,
      sample: (Int) -> Float,
  ): Boolean {
    if (sourceWidth <= 0 || sourceHeight <= 0 || maskWidth <= 0 || maskHeight <= 0 || channels <= 0) {
      return false
    }
    if (sourcePixels.size < sourceWidth * sourceHeight) return false
    val pixels =
        compositeCutoutPixels(
            sourcePixels = sourcePixels,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            maskWidth = maskWidth,
            maskHeight = maskHeight,
            channels = channels,
            sample = sample,
        )
    if (pixels.isEmpty()) return false

    var bitmap: Bitmap? = null
    return try {
      bitmap = Bitmap.createBitmap(sourceWidth, sourceHeight, Bitmap.Config.ARGB_8888)
      bitmap.setPixels(pixels, 0, sourceWidth, 0, 0, sourceWidth, sourceHeight)
      targetFile.parentFile?.mkdirs()
      FileOutputStream(targetFile).use { stream ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
      }
      true
    } catch (exception: IOException) {
      targetFile.delete()
      false
    } finally {
      bitmap?.recycle()
    }
  }

  private const val RGB_MASK = 0x00FFFFFF
}
