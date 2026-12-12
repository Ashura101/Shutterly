package com.shutterly.bridge.preview

import android.graphics.Matrix
import android.view.ViewGroup
import androidx.camera.view.PreviewView
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Computed pixel dimensions for the inner [PreviewView] inside its Fabric container. */
data class PreviewFrameSize(
    val width: Int,
    val height: Int,
)

/** Pure transform parameters aligning a rotated/mirrored overlay buffer to a preview surface. */
data class OverlayDrawTransform(
    val sourcePivotX: Float,
    val sourcePivotY: Float,
    val rotationDegrees: Float,
    val scaleX: Float,
    val scaleY: Float,
    val targetCenterX: Float,
    val targetCenterY: Float,
) {
  fun applyTo(matrix: Matrix) {
    matrix.reset()
    matrix.postTranslate(-sourcePivotX, -sourcePivotY)
    matrix.postRotate(rotationDegrees)
    matrix.postScale(scaleX, scaleY)
    matrix.postTranslate(targetCenterX, targetCenterY)
  }
}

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

  fun computeOverlayDrawTransform(
      sourceWidth: Int,
      sourceHeight: Int,
      viewWidth: Int,
      viewHeight: Int,
      rotationDegrees: Int,
      isMirrored: Boolean,
      resizeMode: String?,
  ): OverlayDrawTransform? {
    if (sourceWidth <= 0 || sourceHeight <= 0 || viewWidth <= 0 || viewHeight <= 0) {
      return null
    }
    val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
    val swapsDimensions = normalizedRotation == 90 || normalizedRotation == 270
    val uprightWidth = if (swapsDimensions) sourceHeight.toFloat() else sourceWidth.toFloat()
    val uprightHeight = if (swapsDimensions) sourceWidth.toFloat() else sourceHeight.toFloat()

    val sx = viewWidth.toFloat() / uprightWidth
    val sy = viewHeight.toFloat() / uprightHeight
    val uniformScale =
        if (normalizeResizeMode(resizeMode) == RESIZE_CONTAIN) {
          min(sx, sy)
        } else {
          max(sx, sy)
        }

    return OverlayDrawTransform(
        sourcePivotX = sourceWidth / 2.0f,
        sourcePivotY = sourceHeight / 2.0f,
        rotationDegrees = normalizedRotation.toFloat(),
        scaleX = if (isMirrored) -uniformScale else uniformScale,
        scaleY = uniformScale,
        targetCenterX = viewWidth / 2.0f,
        targetCenterY = viewHeight / 2.0f,
    )
  }
}
