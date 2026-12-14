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
 * Writes a person-only cutout PNG with alpha from a MediaPipe confidence mask. RGB is white so the
 * JS overlay can tint it; alpha carries the mask confidence. Files live in app-managed reference
 * storage and never replace the user's original photo.
 */
object PersonMaskPngWriter {

  fun write(
      targetFile: File,
      width: Int,
      height: Int,
      channels: Int,
      sample: (Int) -> Float,
  ): Boolean {
    if (width <= 0 || height <= 0 || channels <= 0) return false
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
      val rowBase = y * width * channels
      for (x in 0 until width) {
        val confidence = sample(rowBase + x * channels).coerceIn(0f, 1f)
        val alpha = (confidence * 255f).toInt().coerceIn(0, 255)
        pixels[y * width + x] = (alpha shl 24) or WHITE_RGB
      }
    }

    var bitmap: Bitmap? = null
    return try {
      bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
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

  private const val WHITE_RGB = 0x00FFFFFF
}
