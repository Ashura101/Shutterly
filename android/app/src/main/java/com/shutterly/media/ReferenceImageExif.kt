package com.shutterly.media

import androidx.exifinterface.media.ExifInterface
import java.io.File

/**
 * Shared EXIF orientation handling for reference photos. Keeping the mapping in one place ensures
 * stored dimensions (`GuidedReference.widthPx/heightPx/aspectRatio`) and the rendered thumbnail
 * agree when the file carries a rotation/transpose tag.
 */
internal object ReferenceImageExif {

  fun readOrientation(file: File): Int {
    val orientation =
        runCatching {
              ExifInterface(file.absolutePath).getAttributeInt(
                  ExifInterface.TAG_ORIENTATION,
                  ExifInterface.ORIENTATION_NORMAL,
              )
            }
            .getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    // Some decoders report 0/unset for files without usable EXIF: treat that as upright.
    return orientation.takeIf { it in 1..8 } ?: ExifInterface.ORIENTATION_NORMAL
  }

  /** Clockwise rotation needed to display the stored pixels upright. */
  fun rotationDegrees(orientation: Int): Int =
      when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_TRANSVERSE, ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
      }

  /** True for the 90°/270°/transpose/transverse orientations where stored width/height swap. */
  fun swapsDimensions(orientation: Int): Boolean =
      orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
          orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
          orientation == ExifInterface.ORIENTATION_TRANSVERSE ||
          orientation == ExifInterface.ORIENTATION_ROTATE_270

  fun orientedDimensions(
      widthPx: Int,
      heightPx: Int,
      orientation: Int,
  ): ReferenceImageDimensions =
      if (swapsDimensions(orientation)) {
        ReferenceImageDimensions(widthPx = heightPx, heightPx = widthPx)
      } else {
        ReferenceImageDimensions(widthPx = widthPx, heightPx = heightPx)
      }
}
