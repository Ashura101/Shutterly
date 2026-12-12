package com.shutterly.camera

import kotlin.math.roundToInt

/** Supported native focus peaking overlay highlight colors. */
enum class FocusPeakingColor(val argbColor: Int) {
  RED(0xE6FF3B30.toInt()),
  GREEN(0xE634C759.toInt()),
  BLUE(0xE60A84FF.toInt()),
  YELLOW(0xE6FFD60A.toInt()),
  CYAN(0xE632ADE6.toInt()),
  WHITE(0xE6FFFFFF.toInt());

  companion object {
    fun fromString(value: String?): FocusPeakingColor {
      val normalized = value?.trim()?.uppercase()
      return entries.firstOrNull { it.name == normalized }
          ?: throw IllegalArgumentException(
              "Unsupported focus peaking color '$value'. Expected one of: RED, GREEN, BLUE, YELLOW, CYAN, WHITE.",
          )
    }
  }
}

/** Active configuration for native real-time monitoring tools (histogram, focus peaking, zebras). */
data class MonitoringConfig(
    val histogramEnabled: Boolean = false,
    val rgbHistogramEnabled: Boolean = false,
    val focusPeakingEnabled: Boolean = false,
    val focusPeakingColor: FocusPeakingColor = FocusPeakingColor.RED,
    val focusPeakingSensitivity: Float = DEFAULT_PEAKING_SENSITIVITY,
    val zebraEnabled: Boolean = false,
    val zebraThreshold: Float = DEFAULT_ZEBRA_THRESHOLD,
) {
  /** Whether CameraX `ImageAnalysis` must be attached to the active session. */
  val requiresImageAnalysis: Boolean
    get() = histogramEnabled || focusPeakingEnabled || zebraEnabled

  /** Whether native preview overlay rendering (peaking or zebra) is requested. */
  val requiresOverlayOutput: Boolean
    get() = focusPeakingEnabled || zebraEnabled

  companion object {
    const val MIN_PEAKING_SENSITIVITY = 0.1f
    const val MAX_PEAKING_SENSITIVITY = 1.0f
    const val DEFAULT_PEAKING_SENSITIVITY = 0.5f

    const val MIN_ZEBRA_THRESHOLD = 0.70f
    const val MAX_ZEBRA_THRESHOLD = 1.0f
    const val DEFAULT_ZEBRA_THRESHOLD = 0.95f

    fun clampPeakingSensitivity(value: Float): Float =
        if (value.isFinite()) {
          value.coerceIn(MIN_PEAKING_SENSITIVITY, MAX_PEAKING_SENSITIVITY)
        } else {
          DEFAULT_PEAKING_SENSITIVITY
        }

    fun clampZebraThreshold(value: Float): Float =
        if (value.isFinite()) {
          value.coerceIn(MIN_ZEBRA_THRESHOLD, MAX_ZEBRA_THRESHOLD)
        } else {
          DEFAULT_ZEBRA_THRESHOLD
        }
  }
}

/** Partial update request for native monitoring tools configuration. */
data class MonitoringConfigPatch(
    val histogramEnabled: Boolean? = null,
    val rgbHistogramEnabled: Boolean? = null,
    val focusPeakingEnabled: Boolean? = null,
    val focusPeakingColor: FocusPeakingColor? = null,
    val focusPeakingSensitivity: Float? = null,
    val zebraEnabled: Boolean? = null,
    val zebraThreshold: Float? = null,
)

/** Effective monitoring status returned across the native bridge. */
data class MonitoringStatus(
    val histogramEnabled: Boolean = false,
    val rgbHistogramEnabled: Boolean = false,
    val focusPeakingEnabled: Boolean = false,
    val focusPeakingActive: Boolean = false,
    val focusPeakingColor: FocusPeakingColor = FocusPeakingColor.RED,
    val focusPeakingSensitivity: Float = MonitoringConfig.DEFAULT_PEAKING_SENSITIVITY,
    val zebraEnabled: Boolean = false,
    val zebraThreshold: Float = MonitoringConfig.DEFAULT_ZEBRA_THRESHOLD,
    val isAnalyzerAttached: Boolean = false,
    val isFixedFocus: Boolean = false,
) {
  companion object {
    fun fromConfig(
        config: MonitoringConfig,
        isAnalyzerAttached: Boolean,
        isFixedFocus: Boolean,
    ): MonitoringStatus =
        MonitoringStatus(
            histogramEnabled = config.histogramEnabled,
            rgbHistogramEnabled = config.rgbHistogramEnabled,
            focusPeakingEnabled = config.focusPeakingEnabled,
            focusPeakingActive = config.focusPeakingEnabled && !isFixedFocus,
            focusPeakingColor = config.focusPeakingColor,
            focusPeakingSensitivity = config.focusPeakingSensitivity,
            zebraEnabled = config.zebraEnabled,
            zebraThreshold = config.zebraThreshold,
            isAnalyzerAttached = isAnalyzerAttached,
            isFixedFocus = isFixedFocus,
        )
  }
}

/**
 * Throttled 64-bin normalized luminance (and optional RGB) histogram telemetry emitted across
 * `NativeCamera.onHistogramUpdated`. All bin values are normalized to `[0.0, 1.0]`.
 */
data class HistogramUpdatedEvent(
    val cameraId: String,
    val bins: List<Double>,
    val redBins: List<Double>? = null,
    val greenBins: List<Double>? = null,
    val blueBins: List<Double>? = null,
    val meanLuminance: Double,
    val shadowClippingRatio: Double,
    val highlightClippingRatio: Double,
    val sampleCount: Int,
    val timestampMs: Long = 0L,
) {
  companion object {
    const val BIN_COUNT = 64
  }
}

/**
 * Compact native-only overlay frame rendered directly inside `ShutterlyCameraPreviewView`.
 * Never serialized or sent over the JS bridge.
 */
class MonitoringOverlayFrame(
    val width: Int,
    val height: Int,
    val argbPixels: IntArray,
    val rotationDegrees: Int,
    val isMirrored: Boolean,
)

/** Native preview sink receiving computed peaking/zebra overlay frames in-process. */
interface MonitoringOverlaySink {
  fun onOverlayFrame(frame: MonitoringOverlayFrame)

  fun clear()
}

internal object MonitoringConfigResolver {
  fun applyPatch(current: MonitoringConfig, patch: MonitoringConfigPatch): MonitoringConfig =
      MonitoringConfig(
          histogramEnabled = patch.histogramEnabled ?: current.histogramEnabled,
          rgbHistogramEnabled = patch.rgbHistogramEnabled ?: current.rgbHistogramEnabled,
          focusPeakingEnabled = patch.focusPeakingEnabled ?: current.focusPeakingEnabled,
          focusPeakingColor = patch.focusPeakingColor ?: current.focusPeakingColor,
          focusPeakingSensitivity =
              patch.focusPeakingSensitivity?.let { value ->
                require(value.isFinite()) { "focusPeakingSensitivity must be a finite number." }
                MonitoringConfig.clampPeakingSensitivity(value)
              } ?: current.focusPeakingSensitivity,
          zebraEnabled = patch.zebraEnabled ?: current.zebraEnabled,
          zebraThreshold =
              patch.zebraThreshold?.let { value ->
                require(value.isFinite()) { "zebraThreshold must be a finite number." }
                MonitoringConfig.clampZebraThreshold(value)
              } ?: current.zebraThreshold,
      )

  fun roundTwoDecimals(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
