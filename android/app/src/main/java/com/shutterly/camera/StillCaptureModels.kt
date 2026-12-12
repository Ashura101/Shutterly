package com.shutterly.camera

import com.shutterly.camera.capabilities.CameraDeviceCapability
import com.shutterly.camera.capabilities.SizeInfo
import kotlin.math.abs
import kotlin.math.roundToInt

/** Supported still capture output formats. */
enum class StillCaptureFormat {
  JPEG,
  RAW,
  JPEG_RAW,
  HEIF;

  companion object {
    fun fromString(value: String?): StillCaptureFormat {
      val normalized = value?.trim()?.uppercase()
      return when (normalized) {
        "JPEG", "JPG" -> JPEG
        "RAW", "DNG", "RAW_SENSOR" -> RAW
        "JPEG_RAW", "RAW_JPEG", "JPEG+RAW", "RAW+JPEG" -> JPEG_RAW
        "HEIF", "HEIC" -> HEIF
        else ->
            throw IllegalArgumentException(
                "Unsupported capture format '$value'. Expected one of: JPEG, RAW, JPEG_RAW, HEIF.",
            )
      }
    }
  }
}

/** Stream binding policy controlling whether VideoCapture is bound alongside ImageCapture. */
enum class StreamBindingMode {
  PHOTO_AND_VIDEO,
  STILL_FULL_RES,
  VIDEO_ONLY,
}

/** User-selectable capture resolution entry for a given aspect ratio. */
data class StillResolutionOption(
    val width: Int,
    val height: Int,
    val megapixels: Double,
    val aspectRatio: String,
    val captureWidth: Int = width,
    val captureHeight: Int = height,
)

/** Active still capture pipeline configuration (format, full-res policy, resolution, aspect ratio). */
data class StillCaptureConfig(
    val format: StillCaptureFormat = StillCaptureFormat.JPEG,
    val proPhotoMode: Boolean = false,
    val fullResolution: Boolean = false,
    val targetResolution: SizeInfo? = null,
    val aspectRatio: String = CameraSessionManager.ASPECT_RATIO_4_3,
) {
  /**
   * Unbinds simultaneous VideoCapture whenever Pro Photo, RAW/JPEG+RAW, HEIF, explicit full-res,
   * or a custom target resolution is requested so CameraX achieves native 12.48 MP (`4080×3060`)
   * on Samsung Galaxy S25 `cameraId=0`.
   */
  val requiresFullResStillBinding: Boolean
    get() =
        proPhotoMode ||
            fullResolution ||
            format != StillCaptureFormat.JPEG ||
            targetResolution != null
}

/** Partial update request for still capture configuration. */
data class StillCaptureConfigPatch(
    val format: StillCaptureFormat? = null,
    val proPhotoMode: Boolean? = null,
    val fullResolution: Boolean? = null,
    val targetResolution: SizeInfo? = null,
    val clearTargetResolution: Boolean = false,
    val aspectRatio: String? = null,
)

/** Lifecycle status of a bounded burst capture sequence. */
enum class BurstCaptureState {
  IDLE,
  STARTING,
  CAPTURING,
  FINISHING,
  COMPLETED,
  CANCELLED,
  ERROR,
}

/** Options configuring a bounded burst capture sequence. */
data class BurstCaptureOptions(
    val aspectRatio: String? = null,
    val flashMode: CameraFlashMode? = null,
    val rotationDegrees: Int? = null,
    val maxFrames: Int = DEFAULT_MAX_FRAMES,
    val format: StillCaptureFormat? = null,
    val targetResolution: SizeInfo? = null,
    val maxInFlightCaptures: Int = DEFAULT_MAX_IN_FLIGHT_CAPTURES,
    val maxInFlightSaves: Int = DEFAULT_MAX_IN_FLIGHT_SAVES,
) {
  companion object {
    const val DEFAULT_MAX_FRAMES = 20
    const val MAX_ALLOWED_FRAMES = 30
    const val MAX_ALLOWED_RAW_FRAMES = 10
    const val DEFAULT_MAX_IN_FLIGHT_CAPTURES = 2
    const val DEFAULT_MAX_IN_FLIGHT_SAVES = 3
  }
}

/** Snapshot of active or completed burst capture status. */
data class BurstCaptureStatus(
    val burstId: String? = null,
    val state: BurstCaptureState = BurstCaptureState.IDLE,
    val cameraId: String? = null,
    val lensFacing: String? = null,
    val captureFormat: StillCaptureFormat = StillCaptureFormat.JPEG,
    val isActive: Boolean = false,
    val framesCaptured: Int = 0,
    val framesSaved: Int = 0,
    val failedFrames: Int = 0,
    val inFlightCaptures: Int = 0,
    val inFlightSaves: Int = 0,
    val maxFrames: Int = BurstCaptureOptions.DEFAULT_MAX_FRAMES,
    val latestMediaUri: String? = null,
    val latestThumbnailUri: String? = null,
    val errorMessage: String? = null,
)

/** Emitted (throttled on progress ticks, immediate on lifecycle transitions) during burst capture. */
data class BurstCaptureEvent(
    val burstId: String,
    val state: BurstCaptureState,
    val cameraId: String,
    val lensFacing: String,
    val captureFormat: StillCaptureFormat,
    val isActive: Boolean,
    val framesCaptured: Int,
    val framesSaved: Int,
    val failedFrames: Int,
    val inFlightCaptures: Int,
    val inFlightSaves: Int,
    val maxFrames: Int,
    val latestMediaUri: String? = null,
    val latestThumbnailUri: String? = null,
    val errorMessage: String? = null,
    val timestampMs: Long = 0L,
)

/** Final result returned once a burst capture sequence and all queued MediaStore writes finish. */
data class BurstCaptureResult(
    val burstId: String,
    val state: BurstCaptureState,
    val cameraId: String,
    val lensFacing: String,
    val captureFormat: StillCaptureFormat,
    val framesRequested: Int,
    val framesCaptured: Int,
    val framesSaved: Int,
    val failedFrames: Int,
    val durationMs: Long,
    val items: List<PhotoCaptureResult>,
)

/**
 * Pure helper computing selectable still capture resolutions per aspect ratio (`4:3`, `16:9`,
 * `1:1`, `full`) from a camera's inspected JPEG stream capabilities.
 */
object StillResolutionSelector {
  private const val ASPECT_TOLERANCE = 0.04

  fun getSupportedResolutions(
      device: CameraDeviceCapability?,
      aspectRatio: String,
  ): List<StillResolutionOption> {
    val jpegSizes =
        device
            ?.streamCapabilities
            ?.firstOrNull { it.formatName == "JPEG" }
            ?.resolutions
            ?.filter { it.width > 0 && it.height > 0 }
            .orEmpty()
    if (jpegSizes.isEmpty()) return emptyList()

    return when (aspectRatio.trim().lowercase()) {
      CameraSessionManager.ASPECT_RATIO_16_9 -> filterByRatio(jpegSizes, 16.0 / 9.0, "16:9")
      CameraSessionManager.ASPECT_RATIO_1_1 -> buildSquareOptions(jpegSizes)
      CameraSessionManager.ASPECT_RATIO_FULL ->
          jpegSizes
              .distinctBy { it.width to it.height }
              .sortedByDescending { it.width.toLong() * it.height.toLong() }
              .map {
                StillResolutionOption(
                    width = it.width,
                    height = it.height,
                    megapixels = it.megapixels,
                    aspectRatio = "full",
                    captureWidth = it.width,
                    captureHeight = it.height,
                )
              }
      else -> filterByRatio(jpegSizes, 4.0 / 3.0, CameraSessionManager.ASPECT_RATIO_4_3)
    }
  }

  fun resolveHardwareCaptureSize(
      device: CameraDeviceCapability?,
      aspectRatio: String,
      requested: SizeInfo?,
  ): StillResolutionOption? {
    if (requested == null) return null
    require(requested.width > 0 && requested.height > 0) {
      "targetResolution dimensions must be positive."
    }
    val options = getSupportedResolutions(device, aspectRatio)
    if (options.isEmpty()) {
      return StillResolutionOption(
          width = requested.width,
          height = requested.height,
          megapixels = computeMegapixels(requested.width, requested.height),
          aspectRatio = aspectRatio,
          captureWidth = requested.width,
          captureHeight = requested.height,
      )
    }

    options.firstOrNull {
      (it.width == requested.width && it.height == requested.height) ||
          (it.width == requested.height && it.height == requested.width)
    }?.let { return it }

    val targetArea = requested.width.toLong() * requested.height.toLong()
    return options.minByOrNull { option ->
      abs((option.width.toLong() * option.height.toLong()) - targetArea)
    }
  }

  private fun filterByRatio(
      sizes: List<SizeInfo>,
      targetRatio: Double,
      aspectLabel: String,
  ): List<StillResolutionOption> =
      sizes
          .filter { size ->
            val longSide = maxOf(size.width, size.height).toDouble()
            val shortSide = minOf(size.width, size.height).toDouble()
            if (shortSide <= 0.0) return@filter false
            val ratio = longSide / shortSide
            abs(ratio - targetRatio) / targetRatio <= ASPECT_TOLERANCE
          }
          .distinctBy { it.width to it.height }
          .sortedByDescending { it.width.toLong() * it.height.toLong() }
          .map {
            StillResolutionOption(
                width = it.width,
                height = it.height,
                megapixels = it.megapixels,
                aspectRatio = aspectLabel,
                captureWidth = it.width,
                captureHeight = it.height,
            )
          }

  private fun buildSquareOptions(sizes: List<SizeInfo>): List<StillResolutionOption> {
    val result = linkedMapOf<Pair<Int, Int>, StillResolutionOption>()
    val nativeSquares = filterByRatio(sizes, 1.0, CameraSessionManager.ASPECT_RATIO_1_1)
    for (sq in nativeSquares) {
      val side = minOf(sq.width, sq.height)
      result[side to side] =
          StillResolutionOption(
              width = side,
              height = side,
              megapixels = computeMegapixels(side, side),
              aspectRatio = CameraSessionManager.ASPECT_RATIO_1_1,
              captureWidth = sq.captureWidth,
              captureHeight = sq.captureHeight,
          )
    }

    val fourThree = filterByRatio(sizes, 4.0 / 3.0, CameraSessionManager.ASPECT_RATIO_4_3)
    for (option in fourThree) {
      val side = minOf(option.width, option.height)
      result.putIfAbsent(
          side to side,
          StillResolutionOption(
              width = side,
              height = side,
              megapixels = computeMegapixels(side, side),
              aspectRatio = CameraSessionManager.ASPECT_RATIO_1_1,
              captureWidth = option.captureWidth,
              captureHeight = option.captureHeight,
          ),
      )
    }

    return result.values.sortedByDescending { it.width.toLong() * it.height.toLong() }
  }

  private fun computeMegapixels(width: Int, height: Int): Double =
      ((width.toDouble() * height.toDouble()) / 1_000_000.0 * 100.0).roundToInt() / 100.0
}
