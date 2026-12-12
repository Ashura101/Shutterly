package com.shutterly.bridge.preview

import android.view.ViewGroup
import androidx.camera.view.PreviewView
import kotlin.math.roundToInt

/** Computed pixel dimensions for the inner [PreviewView] inside its Fabric container. */
data class PreviewFrameSize(
    val width: Int,
    val height: Int,
)

/**
 * Pure mapping helpers between React Native preview props (`implementationMode`, `resizeMode`,
 * `aspectRatio`) and CameraX [PreviewView] configuration and bounds.
 */
object PreviewLayoutMapper {
  const val MODE_PERFORMANCE = "performance"
  const val MODE_COMPATIBLE = "compatible"

  const val RESIZE_COVER = "cover"
  const val RESIZE_CONTAIN = "contain"

  const val ASPECT_FULL = "full"
  const val ASPECT_4_3 = "4:3"
  const val ASPECT_16_9 = "16:9"
  const val ASPECT_1_1 = "1:1"

  fun normalizeImplementationMode(mode: String?): String =
      when (mode?.trim()?.lowercase()) {
        MODE_COMPATIBLE -> MODE_COMPATIBLE
        else -> MODE_PERFORMANCE
      }

  fun toPreviewImplementationMode(mode: String?): PreviewView.ImplementationMode =
      when (normalizeImplementationMode(mode)) {
        MODE_COMPATIBLE -> PreviewView.ImplementationMode.COMPATIBLE
        else -> PreviewView.ImplementationMode.PERFORMANCE
      }

  fun normalizeResizeMode(mode: String?): String =
      when (mode?.trim()?.lowercase()) {
        RESIZE_CONTAIN -> RESIZE_CONTAIN
        else -> RESIZE_COVER
      }

  fun toPreviewScaleType(resizeMode: String?): PreviewView.ScaleType =
      when (normalizeResizeMode(resizeMode)) {
        RESIZE_CONTAIN -> PreviewView.ScaleType.FIT_CENTER
        else -> PreviewView.ScaleType.FILL_CENTER
      }

  fun normalizeAspectRatio(aspectRatio: String?): String =
      when (aspectRatio?.trim()) {
        ASPECT_4_3 -> ASPECT_4_3
        ASPECT_16_9 -> ASPECT_16_9
        ASPECT_1_1 -> ASPECT_1_1
        else -> ASPECT_FULL
      }

  fun computePreviewFrameSize(
      containerWidth: Int,
      containerHeight: Int,
      aspectRatio: String?,
  ): PreviewFrameSize {
    val normalized = normalizeAspectRatio(aspectRatio)
    if (normalized == ASPECT_FULL || containerWidth <= 0 || containerHeight <= 0) {
      return PreviewFrameSize(
          width = ViewGroup.LayoutParams.MATCH_PARENT,
          height = ViewGroup.LayoutParams.MATCH_PARENT,
      )
    }

    val isPortrait = containerHeight >= containerWidth
    val targetRatio =
        when (normalized) {
          ASPECT_4_3 -> if (isPortrait) 3f / 4f else 4f / 3f
          ASPECT_16_9 -> if (isPortrait) 9f / 16f else 16f / 9f
          ASPECT_1_1 -> 1f
          else -> {
            return PreviewFrameSize(
                width = ViewGroup.LayoutParams.MATCH_PARENT,
                height = ViewGroup.LayoutParams.MATCH_PARENT,
            )
          }
        }

    val containerRatio = containerWidth.toFloat() / containerHeight.toFloat()
    val width: Int
    val height: Int
    if (containerRatio > targetRatio) {
      height = containerHeight
      width = (containerHeight * targetRatio).roundToInt().coerceIn(1, containerWidth)
    } else {
      width = containerWidth
      height = (containerWidth / targetRatio).roundToInt().coerceIn(1, containerHeight)
    }
    return PreviewFrameSize(width = width, height = height)
  }
}
