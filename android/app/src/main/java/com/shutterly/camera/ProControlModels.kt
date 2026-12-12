package com.shutterly.camera

import android.hardware.camera2.CameraMetadata
import com.shutterly.camera.capabilities.IntRangeInfo
import com.shutterly.camera.capabilities.LensCapabilityProfile
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Control mode for manual vs automatic Pro parameters (ISO, shutter, focus). */
enum class ProControlMode {
  AUTO,
  MANUAL;

  companion object {
    fun fromString(value: String?): ProControlMode {
      val normalized = value?.trim()?.uppercase()
      return entries.firstOrNull { it.name == normalized }
          ?: throw IllegalArgumentException(
              "Unsupported ProControlMode '$value'. Expected AUTO or MANUAL.",
          )
    }
  }
}

/** Supported white balance modes including Camera2 AWB presets and manual Kelvin/RGGB. */
enum class CameraWhiteBalanceMode {
  AUTO,
  INCANDESCENT,
  FLUORESCENT,
  WARM_FLUORESCENT,
  DAYLIGHT,
  CLOUDY_DAYLIGHT,
  TWILIGHT,
  SHADE,
  MANUAL;

  fun toCameraMetadataAwbMode(): Int =
      when (this) {
        AUTO -> CameraMetadata.CONTROL_AWB_MODE_AUTO
        INCANDESCENT -> CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT
        FLUORESCENT -> CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT
        WARM_FLUORESCENT -> CameraMetadata.CONTROL_AWB_MODE_WARM_FLUORESCENT
        DAYLIGHT -> CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT
        CLOUDY_DAYLIGHT -> CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
        TWILIGHT -> CameraMetadata.CONTROL_AWB_MODE_TWILIGHT
        SHADE -> CameraMetadata.CONTROL_AWB_MODE_SHADE
        MANUAL -> CameraMetadata.CONTROL_AWB_MODE_OFF
      }

  fun toCapabilityAwbName(): String =
      when (this) {
        MANUAL -> "OFF"
        else -> name
      }

  companion object {
    fun fromString(value: String?): CameraWhiteBalanceMode {
      val normalized = value?.trim()?.uppercase()
      return entries.firstOrNull { it.name == normalized }
          ?: throw IllegalArgumentException(
              "Unsupported white balance mode '$value'. Expected one of: ${entries.joinToString()}.",
          )
    }
  }
}

/** Manual RGGB color channel gains for Camera2 `COLOR_CORRECTION_GAINS`. */
data class RggbGains(
    val red: Float,
    val greenEven: Float,
    val greenOdd: Float,
    val blue: Float,
) {
  fun clamped(): RggbGains =
      RggbGains(
          red = red.coerceIn(MIN_GAIN, MAX_GAIN),
          greenEven = greenEven.coerceIn(MIN_GAIN, MAX_GAIN),
          greenOdd = greenOdd.coerceIn(MIN_GAIN, MAX_GAIN),
          blue = blue.coerceIn(MIN_GAIN, MAX_GAIN),
      )

  companion object {
    const val MIN_GAIN = 0.5f
    const val MAX_GAIN = 8.0f
  }
}

/** Options for selecting a listed camera lens and optional target zoom ratio (e.g. `1×` / `3×`). */
data class ManualLensOptions(
    val cameraId: String,
    val zoomRatio: Float? = null,
)

/** Active Pro manual control state and hardware guard capabilities for the active camera. */
data class ProControlState(
    val cameraId: String? = null,
    val isoMode: ProControlMode = ProControlMode.AUTO,
    val manualIso: Int? = null,
    val shutterMode: ProControlMode = ProControlMode.AUTO,
    val manualShutterSpeedNs: Long? = null,
    val focusMode: ProControlMode = ProControlMode.AUTO,
    val manualFocusDistanceDiopters: Float? = null,
    val wbMode: CameraWhiteBalanceMode = CameraWhiteBalanceMode.AUTO,
    val colorTemperatureKelvin: Int? = null,
    val rggbGains: RggbGains? = null,
    val afLocked: Boolean = false,
    val aeLocked: Boolean = false,
    val isFixedFocus: Boolean = false,
    val isManualSensorSupported: Boolean = false,
    val isManualFocusSupported: Boolean = false,
    val isManualWhiteBalanceSupported: Boolean = false,
    val isAfLockSupported: Boolean = false,
    val isAeLockSupported: Boolean = false,
    val activePhysicalCameraId: String? = null,
    val hasExplicitRggbGains: Boolean = false,
)

/** Partial update request for Pro manual controls and AE-L / AF-L locks. */
data class ProControlsPatch(
    val isoMode: ProControlMode? = null,
    val manualIso: Int? = null,
    val shutterMode: ProControlMode? = null,
    val manualShutterSpeedNs: Long? = null,
    val focusMode: ProControlMode? = null,
    val manualFocusDistanceDiopters: Float? = null,
    val wbMode: CameraWhiteBalanceMode? = null,
    val colorTemperatureKelvin: Int? = null,
    val rggbGains: RggbGains? = null,
    val afLocked: Boolean? = null,
    val aeLocked: Boolean? = null,
)

/** Live hardware `CaptureResult` telemetry sampled from Camera2 session capture callbacks. */
data class LiveCaptureTelemetry(
    val iso: Int? = null,
    val shutterSpeedNs: Long? = null,
    val focusDistanceDiopters: Float? = null,
    val colorTemperature: Int? = null,
    val rggbGains: RggbGains? = null,
    val activePhysicalCameraId: String? = null,
    val afState: Int? = null,
    val aeState: Int? = null,
    val awbState: Int? = null,
)

/** Throttled live exposure, focus, WB, and physical lens telemetry sent across `NativeCamera`. */
data class ProTelemetryEvent(
    val cameraId: String,
    val activePhysicalCameraId: String? = null,
    val activeFocalLengthMm: Double? = null,
    val activeApertureFNumber: Double? = null,
    val iso: Int? = null,
    val shutterSpeedNs: Long? = null,
    val focusDistanceDiopters: Double? = null,
    val colorTemperature: Int? = null,
    val afLocked: Boolean = false,
    val aeLocked: Boolean = false,
    val isoMode: String = ProControlMode.AUTO.name,
    val shutterMode: String = ProControlMode.AUTO.name,
    val focusMode: String = ProControlMode.AUTO.name,
    val wbMode: String = CameraWhiteBalanceMode.AUTO.name,
    val isFixedFocus: Boolean = false,
    val afState: String? = null,
    val aeState: String? = null,
    val awbState: String? = null,
    val timestampMs: Long = 0L,
)

/** Listener extension or standalone fields are included in [CameraSessionEventListener]. */

/** Platform-neutral Camera2 request overrides resolved from [ProControlState]. */
data class Camera2ManualCaptureRequest(
    val aeModeOff: Boolean = false,
    val sensorSensitivity: Int? = null,
    val sensorExposureTimeNs: Long? = null,
    val aeLock: Boolean? = null,
    val afModeOff: Boolean = false,
    val lensFocusDistance: Float? = null,
    val awbMode: Int? = null,
    val useColorTemperatureCct: Boolean = false,
    val useTransformMatrix: Boolean = false,
    val colorTemperatureKelvin: Int? = null,
    val rggbGains: RggbGains? = null,
) {
  val hasAnyOverride: Boolean
    get() =
        aeModeOff ||
            aeLock != null ||
            afModeOff ||
            awbMode != null ||
            useColorTemperatureCct ||
            useTransformMatrix
}

/** Converts between correlated color temperature (Kelvin) and normalized RGGB channel gains. */
object ColorTemperatureConverter {
  const val DEFAULT_KELVIN = 5500
  const val MIN_KELVIN = 2000
  const val MAX_KELVIN = 10000

  /**
   * Computes white-balance compensation [RggbGains] for a scene illuminated at [kelvin] K.
   * Warmer light (< 5500K) attenuates red and boosts blue; cooler light (> 5500K) boosts red and
   * attenuates blue.
   */
  fun kelvinToRggbGains(kelvin: Int): RggbGains {
    val clamped = kelvin.coerceIn(MIN_KELVIN, MAX_KELVIN)
    val (r, g, b) = blackbodyRgb(clamped)
    val redGain = (g / r).coerceIn(RggbGains.MIN_GAIN, RggbGains.MAX_GAIN)
    val blueGain = (g / b).coerceIn(RggbGains.MIN_GAIN, RggbGains.MAX_GAIN)
    return RggbGains(
        red = redGain,
        greenEven = 1.0f,
        greenOdd = 1.0f,
        blue = blueGain,
    )
  }

  /** Estimates correlated color temperature (Kelvin) from [RggbGains] via monotonic search. */
  fun rggbGainsToKelvin(gains: RggbGains): Int {
    val green = ((gains.greenEven + gains.greenOdd) / 2.0f).coerceAtLeast(0.01f)
    val targetRatio = ((gains.red / green) / (gains.blue / green).coerceAtLeast(0.01f))
    var low = MIN_KELVIN
    var high = MAX_KELVIN
    for (i in 0 until 16) {
      val mid = (low + high) / 2
      val midGains = kelvinToRggbGains(mid)
      val midRatio = midGains.red / midGains.blue
      if (midRatio < targetRatio) {
        low = mid
      } else {
        high = mid
      }
    }
    val lowGains = kelvinToRggbGains(low)
    val highGains = kelvinToRggbGains(high)
    val lowDiff = abs((lowGains.red / lowGains.blue) - targetRatio)
    val highDiff = abs((highGains.red / highGains.blue) - targetRatio)
    return if (lowDiff <= highDiff) low else high
  }

  private fun blackbodyRgb(kelvin: Int): Triple<Float, Float, Float> {
    val temp = kelvin / 100.0
    val red =
        if (temp <= 66.0) {
          255.0
        } else {
          329.698727446 * (temp - 60.0).pow(-0.1332047592)
        }
    val green =
        if (temp <= 66.0) {
          99.4708025861 * ln(temp) - 161.1195681661
        } else {
          288.1221695283 * (temp - 60.0).pow(-0.0755148492)
        }
    val blue =
        when {
          temp >= 66.0 -> 255.0
          temp <= 19.0 -> 1.0
          else -> 138.5177312231 * ln(temp - 10.0) - 305.0447927307
        }
    return Triple(
        red.coerceIn(1.0, 255.0).toFloat(),
        green.coerceIn(1.0, 255.0).toFloat(),
        blue.coerceIn(1.0, 255.0).toFloat(),
    )
  }
}

/**
 * Pure state resolver that clamps manual parameters to queried hardware bounds, enforces fixed-focus
 * and unsupported-capability guards, and translates [ProControlState] into Camera2 request options.
 */
object ProControlResolver {

  private const val DEFAULT_SEED_ISO = 100
  private const val DEFAULT_SEED_SHUTTER_NS = 16_666_667L // ~1/60s

  fun resolve(
      current: ProControlState,
      patch: ProControlsPatch,
      profile: LensCapabilityProfile?,
      isFixedFocusAtActiveZoom: Boolean,
      liveTelemetry: LiveCaptureTelemetry?,
      activePhysicalCameraId: String? = current.activePhysicalCameraId,
  ): ProControlState {
    val cameraId = profile?.cameraId ?: current.cameraId
    val supportsManualSensor =
        profile?.let {
          it.supportsManualSensor && it.isoRange != null && it.exposureTimeRangeNs != null
        } ?: false
    val supportsManualFocus =
        !isFixedFocusAtActiveZoom &&
            (profile?.minimumFocusDistanceDiopters?.let { it > 0.0f } == true)
    val supportsManualWb = profile?.supportsManualWhiteBalance == true
    val supportsAfLock = !isFixedFocusAtActiveZoom && (profile?.supportsAutoFocus == true)
    val supportsAeLock = profile?.aeLockAvailable == true || supportsManualSensor

    // 1. ISO
    val requestedIsoMode =
        when {
          patch.isoMode != null -> patch.isoMode
          patch.manualIso != null -> ProControlMode.MANUAL
          else -> current.isoMode
        }
    val effectiveIsoMode =
        if (supportsManualSensor && requestedIsoMode == ProControlMode.MANUAL) {
          ProControlMode.MANUAL
        } else {
          ProControlMode.AUTO
        }
    val effectiveIso =
        if (effectiveIsoMode == ProControlMode.MANUAL) {
          val targetIso =
              patch.manualIso
                  ?: current.manualIso
                  ?: liveTelemetry?.iso
                  ?: DEFAULT_SEED_ISO
          clampInt(targetIso, profile?.isoRange)
        } else {
          null
        }

    // 2. Shutter speed
    val requestedShutterMode =
        when {
          patch.shutterMode != null -> patch.shutterMode
          patch.manualShutterSpeedNs != null -> ProControlMode.MANUAL
          else -> current.shutterMode
        }
    val effectiveShutterMode =
        if (supportsManualSensor && requestedShutterMode == ProControlMode.MANUAL) {
          ProControlMode.MANUAL
        } else {
          ProControlMode.AUTO
        }
    val effectiveShutterNs =
        if (effectiveShutterMode == ProControlMode.MANUAL) {
          val targetNs =
              patch.manualShutterSpeedNs
                  ?: current.manualShutterSpeedNs
                  ?: liveTelemetry?.shutterSpeedNs
                  ?: DEFAULT_SEED_SHUTTER_NS
          clampLong(targetNs, profile?.exposureTimeRangeNs)
        } else {
          null
        }

    // 3. Manual focus with fixed-focus guard
    val requestedFocusMode =
        when {
          patch.focusMode != null -> patch.focusMode
          patch.manualFocusDistanceDiopters != null -> ProControlMode.MANUAL
          else -> current.focusMode
        }
    val effectiveFocusMode =
        if (supportsManualFocus && requestedFocusMode == ProControlMode.MANUAL) {
          ProControlMode.MANUAL
        } else {
          ProControlMode.AUTO
        }
    val maxDiopters = profile?.minimumFocusDistanceDiopters ?: 0.0f
    val effectiveFocusDiopters =
        if (effectiveFocusMode == ProControlMode.MANUAL) {
          val targetFocus =
              patch.manualFocusDistanceDiopters
                  ?: current.manualFocusDistanceDiopters
                  ?: liveTelemetry?.focusDistanceDiopters
                  ?: profile?.hyperfocalDistanceDiopters
                  ?: 0.0f
          targetFocus.coerceIn(0.0f, maxDiopters)
        } else {
          null
        }

    // 4. White balance presets + manual Kelvin / RGGB
    val requestedWbMode =
        when {
          patch.wbMode != null -> patch.wbMode
          patch.colorTemperatureKelvin != null || patch.rggbGains != null ->
              CameraWhiteBalanceMode.MANUAL
          else -> current.wbMode
        }
    val effectiveWbMode = resolveSupportedWbMode(requestedWbMode, profile, supportsManualWb)
    val tempRange =
        profile?.colorTemperatureRange
            ?: IntRangeInfo(ColorTemperatureConverter.MIN_KELVIN, ColorTemperatureConverter.MAX_KELVIN)
    val effectiveKelvin: Int?
    val effectiveGains: RggbGains?
    val explicitRggb: Boolean
    if (effectiveWbMode == CameraWhiteBalanceMode.MANUAL) {
      if (patch.rggbGains != null && patch.colorTemperatureKelvin == null) {
        val clampedGains = patch.rggbGains.clamped()
        effectiveGains = clampedGains
        effectiveKelvin =
            clampInt(ColorTemperatureConverter.rggbGainsToKelvin(clampedGains), tempRange)
        explicitRggb = true
      } else {
        val rawKelvin =
            patch.colorTemperatureKelvin
                ?: current.colorTemperatureKelvin
                ?: liveTelemetry?.colorTemperature
                ?: ColorTemperatureConverter.DEFAULT_KELVIN
        val clampedKelvin = clampInt(rawKelvin, tempRange)
        effectiveKelvin = clampedKelvin
        if (patch.rggbGains != null) {
          effectiveGains = patch.rggbGains.clamped()
          explicitRggb = true
        } else {
          effectiveGains = ColorTemperatureConverter.kelvinToRggbGains(clampedKelvin)
          explicitRggb =
              patch.colorTemperatureKelvin == null && current.hasExplicitRggbGains
        }
      }
    } else {
      effectiveKelvin = null
      effectiveGains = null
      explicitRggb = false
    }

    // 5. Independent AF-L and AE-L locks
    val effectiveAfLocked =
        if (!supportsAfLock) {
          false
        } else if (effectiveFocusMode == ProControlMode.MANUAL) {
          // Switching to manual focus implicitly fixes focus; explicit unlock returns only if AF-L toggled
          patch.afLocked ?: current.afLocked
        } else {
          patch.afLocked ?: current.afLocked
        }

    val effectiveAeLocked =
        if (!supportsAeLock) {
          false
        } else {
          patch.aeLocked ?: current.aeLocked
        }

    return ProControlState(
        cameraId = cameraId,
        isoMode = effectiveIsoMode,
        manualIso = effectiveIso,
        shutterMode = effectiveShutterMode,
        manualShutterSpeedNs = effectiveShutterNs,
        focusMode = effectiveFocusMode,
        manualFocusDistanceDiopters = effectiveFocusDiopters,
        wbMode = effectiveWbMode,
        colorTemperatureKelvin = effectiveKelvin,
        rggbGains = effectiveGains,
        afLocked = effectiveAfLocked,
        aeLocked = effectiveAeLocked,
        isFixedFocus = isFixedFocusAtActiveZoom,
        isManualSensorSupported = supportsManualSensor,
        isManualFocusSupported = supportsManualFocus,
        isManualWhiteBalanceSupported = supportsManualWb,
        isAfLockSupported = supportsAfLock,
        isAeLockSupported = supportsAeLock,
        activePhysicalCameraId = activePhysicalCameraId,
        hasExplicitRggbGains = explicitRggb,
    )
  }

  /**
   * Translates [state] into platform-neutral Camera2 request overrides.
   * When either ISO or shutter is MANUAL, Camera2 requires `CONTROL_AE_MODE_OFF` with both
   * `SENSOR_SENSITIVITY` and `SENSOR_EXPOSURE_TIME` populated (seeding the AUTO half from live
   * telemetry clamped to hardware range).
   */
  fun toCamera2Request(
      state: ProControlState,
      profile: LensCapabilityProfile?,
      liveTelemetry: LiveCaptureTelemetry?,
      lockedFocusDistanceFallback: Float? = null,
  ): Camera2ManualCaptureRequest {
    val manualExposureActive =
        state.isManualSensorSupported &&
            (state.isoMode == ProControlMode.MANUAL || state.shutterMode == ProControlMode.MANUAL)

    val resolvedIso =
        if (manualExposureActive) {
          val seedIso =
              state.manualIso ?: liveTelemetry?.iso ?: DEFAULT_SEED_ISO
          clampInt(seedIso, profile?.isoRange)
        } else {
          null
        }
    val resolvedShutterNs =
        if (manualExposureActive) {
          val seedNs =
              state.manualShutterSpeedNs ?: liveTelemetry?.shutterSpeedNs ?: DEFAULT_SEED_SHUTTER_NS
          clampLong(seedNs, profile?.exposureTimeRangeNs)
        } else {
          null
        }

    val aeLockOverride: Boolean? =
        when {
          manualExposureActive -> null
          state.aeLocked && state.isAeLockSupported -> true
          else -> null
        }

    val manualOrLockedFocus =
        !state.isFixedFocus &&
            ((state.focusMode == ProControlMode.MANUAL && state.isManualFocusSupported) ||
                (state.afLocked && state.isAfLockSupported))
    val maxDiopters = profile?.minimumFocusDistanceDiopters ?: 0.0f
    val focusDistanceOverride =
        if (manualOrLockedFocus) {
          val rawFocus =
              when (state.focusMode) {
                ProControlMode.MANUAL -> state.manualFocusDistanceDiopters
                ProControlMode.AUTO ->
                    lockedFocusDistanceFallback
                        ?: liveTelemetry?.focusDistanceDiopters
                        ?: profile?.hyperfocalDistanceDiopters
              } ?: 0.0f
          rawFocus.coerceIn(0.0f, maxDiopters)
        } else {
          null
        }

    var awbModeOverride: Int? = null
    var useCct = false
    var useMatrix = false
    var cctKelvin: Int? = null
    var matrixGains: RggbGains? = null

    if (state.wbMode == CameraWhiteBalanceMode.MANUAL && state.isManualWhiteBalanceSupported) {
      awbModeOverride = CameraMetadata.CONTROL_AWB_MODE_OFF
      val supportsCct = profile?.colorCorrectionModes?.contains("CCT") == true
      if (supportsCct && state.colorTemperatureKelvin != null && !state.hasExplicitRggbGains) {
        useCct = true
        cctKelvin = state.colorTemperatureKelvin
      } else {
        useMatrix = true
        matrixGains =
            state.rggbGains
                ?: state.colorTemperatureKelvin?.let(ColorTemperatureConverter::kelvinToRggbGains)
                ?: ColorTemperatureConverter.kelvinToRggbGains(ColorTemperatureConverter.DEFAULT_KELVIN)
      }
    } else if (state.wbMode != CameraWhiteBalanceMode.AUTO) {
      awbModeOverride = state.wbMode.toCameraMetadataAwbMode()
    }

    return Camera2ManualCaptureRequest(
        aeModeOff = manualExposureActive,
        sensorSensitivity = resolvedIso,
        sensorExposureTimeNs = resolvedShutterNs,
        aeLock = aeLockOverride,
        afModeOff = manualOrLockedFocus,
        lensFocusDistance = focusDistanceOverride,
        awbMode = awbModeOverride,
        useColorTemperatureCct = useCct,
        useTransformMatrix = useMatrix,
        colorTemperatureKelvin = cctKelvin,
        rggbGains = matrixGains,
    )
  }

  private fun resolveSupportedWbMode(
      requested: CameraWhiteBalanceMode,
      profile: LensCapabilityProfile?,
      supportsManualWb: Boolean,
  ): CameraWhiteBalanceMode {
    if (requested == CameraWhiteBalanceMode.AUTO) return CameraWhiteBalanceMode.AUTO
    if (requested == CameraWhiteBalanceMode.MANUAL) {
      return if (supportsManualWb) CameraWhiteBalanceMode.MANUAL else CameraWhiteBalanceMode.AUTO
    }
    val supportedModes = profile?.awbModes.orEmpty()
    if (supportedModes.isEmpty()) return requested
    return if (supportedModes.contains(requested.toCapabilityAwbName())) {
      requested
    } else {
      CameraWhiteBalanceMode.AUTO
    }
  }

  private fun clampInt(value: Int, range: IntRangeInfo?): Int {
    if (range == null || range.min > range.max) return value
    return value.coerceIn(range.min, range.max)
  }

  private fun clampLong(value: Long, range: com.shutterly.camera.capabilities.LongRangeInfo?): Long {
    if (range == null || range.min > range.max) return value
    return value.coerceIn(range.min, range.max)
  }

  fun afStateName(state: Int?): String? =
      when (state) {
        CameraMetadata.CONTROL_AF_STATE_INACTIVE -> "INACTIVE"
        CameraMetadata.CONTROL_AF_STATE_PASSIVE_SCAN -> "PASSIVE_SCAN"
        CameraMetadata.CONTROL_AF_STATE_PASSIVE_FOCUSED -> "PASSIVE_FOCUSED"
        CameraMetadata.CONTROL_AF_STATE_ACTIVE_SCAN -> "ACTIVE_SCAN"
        CameraMetadata.CONTROL_AF_STATE_FOCUSED_LOCKED -> "FOCUSED_LOCKED"
        CameraMetadata.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED -> "NOT_FOCUSED_LOCKED"
        CameraMetadata.CONTROL_AF_STATE_PASSIVE_UNFOCUSED -> "PASSIVE_UNFOCUSED"
        else -> null
      }

  fun aeStateName(state: Int?): String? =
      when (state) {
        CameraMetadata.CONTROL_AE_STATE_INACTIVE -> "INACTIVE"
        CameraMetadata.CONTROL_AE_STATE_SEARCHING -> "SEARCHING"
        CameraMetadata.CONTROL_AE_STATE_CONVERGED -> "CONVERGED"
        CameraMetadata.CONTROL_AE_STATE_LOCKED -> "LOCKED"
        CameraMetadata.CONTROL_AE_STATE_FLASH_REQUIRED -> "FLASH_REQUIRED"
        CameraMetadata.CONTROL_AE_STATE_PRECAPTURE -> "PRECAPTURE"
        else -> null
      }

  fun awbStateName(state: Int?): String? =
      when (state) {
        CameraMetadata.CONTROL_AWB_STATE_INACTIVE -> "INACTIVE"
        CameraMetadata.CONTROL_AWB_STATE_SEARCHING -> "SEARCHING"
        CameraMetadata.CONTROL_AWB_STATE_CONVERGED -> "CONVERGED"
        CameraMetadata.CONTROL_AWB_STATE_LOCKED -> "LOCKED"
        else -> null
      }
}
