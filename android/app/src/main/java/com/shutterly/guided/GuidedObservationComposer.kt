package com.shutterly.guided

import com.shutterly.media.NormalizedLandmark
import com.shutterly.media.NormalizedRect

/**
 * Pure composition of a display-oriented [GuidedFrameObservation] from raw inference output. Kept
 * separate from [GuidedFrameAnalyzer] so the rotation/mirroring merge can be unit-tested without
 * Android graphics or MediaPipe native libraries.
 */
object GuidedObservationComposer {

  fun compose(
      frameTimestampMs: Long,
      rawLandmarks: List<NormalizedLandmark>,
      faceBounds: NormalizedRect?,
      personMask: PersonMaskSummary?,
      frameWidth: Int,
      frameHeight: Int,
      orientation: FrameOrientation,
  ): GuidedFrameObservation {
    val landmarks = GuidedCoordinateMath.transformLandmarks(rawLandmarks, orientation)
    val bodyBounds =
        GuidedCoordinateMath.boundsOf(rawLandmarks)?.let {
          GuidedCoordinateMath.transformRect(it, orientation)
        }
    return GuidedFrameObservation(
        frameTimestampMs = frameTimestampMs,
        landmarks = landmarks,
        bodyBounds = bodyBounds,
        faceBounds = faceBounds?.let { GuidedCoordinateMath.transformRect(it, orientation) },
        personMask = personMask?.orient(orientation),
        confidence = GuidedCoordinateMath.confidenceOf(rawLandmarks),
        frameWidth = frameWidth,
        frameHeight = frameHeight,
        rotationDegrees = orientation.rotationDegrees,
        mirrored = orientation.mirrored,
    )
  }

  private fun PersonMaskSummary.orient(orientation: FrameOrientation): PersonMaskSummary {
    val orientedBounds = bounds ?: return this
    return copy(bounds = GuidedCoordinateMath.transformRect(orientedBounds, orientation))
  }
}
