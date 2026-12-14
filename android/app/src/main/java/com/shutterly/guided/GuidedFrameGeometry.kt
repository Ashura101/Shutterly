package com.shutterly.guided

import com.shutterly.media.NormalizedLandmark
import com.shutterly.media.NormalizedRect
import kotlin.math.max
import kotlin.math.min

/**
 * Orientation of a camera frame relative to the upright, display-oriented space used by guided
 * matching and UI overlays.
 *
 * @property rotationDegrees clockwise rotation needed to make the source frame upright (mirrors
 *   `ImageInfo.rotationDegrees`), normalized to 0/90/180/270.
 * @property mirrored true when the displayed frame is horizontally flipped (front lens).
 */
data class FrameOrientation(
    val rotationDegrees: Int = 0,
    val mirrored: Boolean = false,
) {
  companion object {
    fun of(rotationDegrees: Int, lensFacing: String?): FrameOrientation =
        FrameOrientation(
            rotationDegrees = GuidedCoordinateMath.normalizeQuarterTurn(rotationDegrees),
            mirrored = GuidedCoordinateMath.isFrontFacing(lensFacing),
        )

    fun forCamera(rotationDegrees: Int, isMirrored: Boolean): FrameOrientation =
        FrameOrientation(
            rotationDegrees = GuidedCoordinateMath.normalizeQuarterTurn(rotationDegrees),
            mirrored = isMirrored,
        )
  }
}

/**
 * Pure coordinate normalization for guided CV results. Landmarks are normalized `[0,1]` in the
 * source frame; this module rotates them clockwise into upright space and optionally mirrors them
 * horizontally so front and rear lenses share one display-oriented coordinate system.
 */
object GuidedCoordinateMath {

  fun normalizeQuarterTurn(degrees: Int): Int {
    val normalized = ((degrees % 360) + 360) % 360
    return (normalized / 90) * 90
  }

  fun isFrontFacing(lensFacing: String?): Boolean =
      lensFacing?.equals("FRONT", ignoreCase = true) == true

  fun rotatePoint(x: Float, y: Float, rotationDegrees: Int): Pair<Float, Float> =
      when (normalizeQuarterTurn(rotationDegrees)) {
        90 -> (1f - y) to x
        180 -> (1f - x) to (1f - y)
        270 -> y to (1f - x)
        else -> x to y
      }

  fun transformPoint(x: Float, y: Float, orientation: FrameOrientation): Pair<Float, Float> {
    val (rotatedX, rotatedY) = rotatePoint(x, y, orientation.rotationDegrees)
    val displayX = if (orientation.mirrored) 1f - rotatedX else rotatedX
    return displayX.coerceIn(0f, 1f) to rotatedY.coerceIn(0f, 1f)
  }

  fun transformLandmarks(
      landmarks: List<NormalizedLandmark>,
      orientation: FrameOrientation,
  ): List<NormalizedLandmark> =
      landmarks.map { landmark ->
        val (x, y) = transformPoint(landmark.x, landmark.y, orientation)
        landmark.copy(x = x, y = y)
      }

  fun transformRect(rect: NormalizedRect, orientation: FrameOrientation): NormalizedRect {
    val corners =
        listOf(
            transformPoint(rect.left, rect.top, orientation),
            transformPoint(rect.right, rect.top, orientation),
            transformPoint(rect.left, rect.bottom, orientation),
            transformPoint(rect.right, rect.bottom, orientation),
        )
    val xs = corners.map { it.first }
    val ys = corners.map { it.second }
    return NormalizedRect(
        left = xs.min().coerceIn(0f, 1f),
        top = ys.min().coerceIn(0f, 1f),
        right = xs.max().coerceIn(0f, 1f),
        bottom = ys.max().coerceIn(0f, 1f),
    )
  }

  /**
   * Bounding box of landmarks that are confidently visible. Returns null when no landmark clears
   * [minVisibility] (camera frame with no usable body).
   */
  fun boundsOf(
      landmarks: List<NormalizedLandmark>,
      minVisibility: Float = DEFAULT_MIN_VISIBILITY,
  ): NormalizedRect? {
    val visible =
        landmarks.filter { (it.visibility ?: 1f) >= minVisibility && it.x.isFinite() && it.y.isFinite() }
    if (visible.isEmpty()) return null
    val left = visible.minOf { it.x }.coerceIn(0f, 1f)
    val top = visible.minOf { it.y }.coerceIn(0f, 1f)
    val right = visible.maxOf { it.x }.coerceIn(0f, 1f)
    val bottom = visible.maxOf { it.y }.coerceIn(0f, 1f)
    return NormalizedRect(left = left, top = top, right = right, bottom = bottom)
  }

  /** Mean landmark visibility (or presence when visibility is absent), clamped to `[0,1]`. */
  fun confidenceOf(landmarks: List<NormalizedLandmark>): Float {
    if (landmarks.isEmpty()) return 0f
    val sum = landmarks.sumOf { (it.visibility ?: 0.5f).toDouble() }
    return (sum / landmarks.size).toFloat().coerceIn(0f, 1f)
  }

  /** Normalizes a pixel rectangle (e.g. ML Kit face bounds) against frame dimensions. */
  fun normalizePixelRect(
      left: Int,
      top: Int,
      right: Int,
      bottom: Int,
      frameWidth: Int,
      frameHeight: Int,
  ): NormalizedRect {
    if (frameWidth <= 0 || frameHeight <= 0) {
      return NormalizedRect(0f, 0f, 0f, 0f)
    }
    val safeLeft = min(left, right).coerceIn(0, frameWidth).toFloat() / frameWidth
    val safeTop = min(top, bottom).coerceIn(0, frameHeight).toFloat() / frameHeight
    val safeRight = max(left, right).coerceIn(0, frameWidth).toFloat() / frameWidth
    val safeBottom = max(top, bottom).coerceIn(0, frameHeight).toFloat() / frameHeight
    return NormalizedRect(
        left = safeLeft,
        top = safeTop,
        right = safeRight,
        bottom = safeBottom,
    )
  }

  const val DEFAULT_MIN_VISIBILITY = 0.3f
}
