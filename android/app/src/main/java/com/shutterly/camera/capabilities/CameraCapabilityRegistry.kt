package com.shutterly.camera.capabilities

import kotlin.math.abs
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Normalized runtime capability profile derived from [CameraDeviceCapability]. */
data class LensCapabilityProfile(
    val cameraId: String,
    val lensFacing: String,
    val listedInCameraIdList: Boolean,
    val isPhysicalOnly: Boolean,
    val isLogicalMultiCamera: Boolean,
    val physicalCameraIds: List<String>,
    val focalLengthsMm: List<Float>,
    val aperturesFNumber: List<Float>,
    val zoomRatioRange: FloatRangeInfo,
    val hasFlashUnit: Boolean,
    val supportsTorch: Boolean,
    val exposureCompensationRange: IntRangeInfo,
    val exposureCompensationStep: Double,
    val supportsExposureCompensation: Boolean,
    val minimumFocusDistanceDiopters: Float?,
    val isFixedFocus: Boolean,
    val supportsAutoFocus: Boolean,
    val supportsRaw: Boolean,
    val supportsTenBitDynamicRange: Boolean,
    val supportedExtensions: List<String>,
    val isoRange: IntRangeInfo? = null,
    val exposureTimeRangeNs: LongRangeInfo? = null,
    val hyperfocalDistanceDiopters: Float? = null,
    val awbModes: List<String> = emptyList(),
    val colorCorrectionModes: List<String> = emptyList(),
    val colorTemperatureRange: IntRangeInfo? = null,
    val supportsManualSensor: Boolean = false,
    val supportsManualWhiteBalance: Boolean = false,
    val supportsColorTemperature: Boolean = false,
    val aeLockAvailable: Boolean = false,
    val awbLockAvailable: Boolean = false,
    val supportsOpticalStabilization: Boolean = false,
    val supportedStillFormats: List<String> = emptyList(),
    val supportsHeif: Boolean = false,
    val videoCapabilities: VideoCapabilitiesSummary? = null,
)

/** Preset zoom/camera entry for the camera HUD (e.g., 0.6×, 1×, 3× rear; 1× front). */
data class LensPreset(
    val id: String,
    val label: String,
    val targetCameraId: String,
    val zoomRatio: Float,
    val lensFacing: String,
    val isDefault: Boolean,
    val isFixedFocus: Boolean,
)

/**
 * Runtime registry caching inspected camera capabilities, per-lens profiles, zoom/EV ranges,
 * flash/torch availability, focus capability, and S25-compatible lens presets.
 */
class CameraCapabilityRegistry {

  private data class RegistrySnapshot(
      val rawSnapshot: CameraCapabilityMatrixSnapshot?,
      val profilesById: Map<String, LensCapabilityProfile>,
      val presetsByFacing: Map<String, List<LensPreset>>,
      val primaryCameraByFacing: Map<String, String>,
  )

  private val inspectMutex = Mutex()

  @Volatile
  private var current =
      RegistrySnapshot(
          rawSnapshot = null,
          profilesById = emptyMap(),
          presetsByFacing = emptyMap(),
          primaryCameraByFacing = emptyMap(),
      )

  fun hasCachedCapabilities(): Boolean = current.rawSnapshot != null

  fun getCachedSnapshot(): CameraCapabilityMatrixSnapshot? = current.rawSnapshot

  /**
   * Returns the cached capability snapshot or invokes [inspector] once to populate the registry.
   */
  suspend fun getOrInspect(
      forceRefresh: Boolean = false,
      inspector: suspend () -> CameraCapabilityMatrixSnapshot,
  ): CameraCapabilityMatrixSnapshot {
    if (!forceRefresh) {
      current.rawSnapshot?.let { return it }
    }
    return inspectMutex.withLock {
      if (!forceRefresh) {
        current.rawSnapshot?.let { return@withLock it }
      }
      val snapshot = inspector()
      update(snapshot)
      snapshot
    }
  }

  /** Rebuilds derived lens profiles and presets from [snapshot] atomically. */
  fun update(snapshot: CameraCapabilityMatrixSnapshot) {
    val profiles = LinkedHashMap<String, LensCapabilityProfile>(snapshot.cameras.size)
    for (device in snapshot.cameras) {
      profiles[device.cameraId] = toLensProfile(device)
    }

    val listedByFacing = profiles.values.filter { it.listedInCameraIdList }.groupBy { it.lensFacing }
    val primaryByFacing = LinkedHashMap<String, String>()
    val presetsByFacing = LinkedHashMap<String, List<LensPreset>>()

    val rearPrimary = selectPrimaryRearCamera(listedByFacing["BACK"].orEmpty(), snapshot.cameras)
    if (rearPrimary != null) {
      primaryByFacing["BACK"] = rearPrimary.cameraId
      presetsByFacing["BACK"] =
          buildRearPresets(
              primary = rearPrimary,
              listedRear = listedByFacing["BACK"].orEmpty(),
              allProfiles = profiles,
          )
    }

    val frontPrimary = selectPrimaryFrontCamera(listedByFacing["FRONT"].orEmpty(), snapshot.cameras)
    if (frontPrimary != null) {
      primaryByFacing["FRONT"] = frontPrimary.cameraId
      presetsByFacing["FRONT"] = listOf(buildFrontPreset(frontPrimary))
    }

    current =
        RegistrySnapshot(
            rawSnapshot = snapshot,
            profilesById = profiles,
            presetsByFacing = presetsByFacing,
            primaryCameraByFacing = primaryByFacing,
        )
  }

  fun clear() {
    current =
        RegistrySnapshot(
            rawSnapshot = null,
            profilesById = emptyMap(),
            presetsByFacing = emptyMap(),
            primaryCameraByFacing = emptyMap(),
        )
  }

  fun getLensProfile(cameraId: String): LensCapabilityProfile? = current.profilesById[cameraId]

  fun getAllListedLenses(): List<LensCapabilityProfile> =
      current.profilesById.values.filter { it.listedInCameraIdList }

  fun getPrimaryCameraId(lensFacing: String): String? =
      current.primaryCameraByFacing[lensFacing.uppercase()]

  fun getPresets(lensFacing: String): List<LensPreset> =
      current.presetsByFacing[lensFacing.uppercase()].orEmpty()

  fun getDefaultPreset(lensFacing: String): LensPreset? {
    val presets = getPresets(lensFacing)
    return presets.firstOrNull { it.isDefault } ?: presets.firstOrNull()
  }

  fun clampZoomRatio(cameraId: String, requestedZoom: Float): Float {
    val range = current.profilesById[cameraId]?.zoomRatioRange ?: return 1.0f
    return requestedZoom.coerceIn(range.min, range.max)
  }

  fun clampExposureCompensationIndex(cameraId: String, requestedIndex: Int): Int {
    val profile = current.profilesById[cameraId] ?: return 0
    if (!profile.supportsExposureCompensation) return 0
    return requestedIndex.coerceIn(
        profile.exposureCompensationRange.min,
        profile.exposureCompensationRange.max,
    )
  }

  /** Clamps [requestedIso] to the hardware `SENSOR_INFO_SENSITIVITY_RANGE`, or `null` if unavailable. */
  fun clampIso(cameraId: String, requestedIso: Int): Int? {
    val range = current.profilesById[cameraId]?.isoRange ?: return null
    if (range.min > range.max) return null
    return requestedIso.coerceIn(range.min, range.max)
  }

  /** Clamps [requestedNs] to `SENSOR_INFO_EXPOSURE_TIME_RANGE`, or `null` if unavailable. */
  fun clampShutterSpeedNs(cameraId: String, requestedNs: Long): Long? {
    val range = current.profilesById[cameraId]?.exposureTimeRangeNs ?: return null
    if (range.min > range.max) return null
    return requestedNs.coerceIn(range.min, range.max)
  }

  /**
   * Clamps [requestedDiopters] to `[0f, minimumFocusDistanceDiopters]`, returning `null` if focus
   * is fixed at [zoomRatio] or minimum focus distance is unavailable.
   */
  fun clampFocusDistanceDiopters(
      cameraId: String,
      requestedDiopters: Float,
      zoomRatio: Float = 1.0f,
  ): Float? {
    if (isFixedFocusAtZoom(cameraId, zoomRatio)) return null
    val profile = current.profilesById[cameraId] ?: return null
    val maxDiopters = profile.minimumFocusDistanceDiopters ?: return null
    if (maxDiopters <= 0.0f) return null
    return requestedDiopters.coerceIn(0.0f, maxDiopters)
  }

  /** Clamps [requestedKelvin] to the supported color temperature range, or `null` if unsupported. */
  fun clampColorTemperatureKelvin(cameraId: String, requestedKelvin: Int): Int? {
    val profile = current.profilesById[cameraId] ?: return null
    if (!profile.supportsManualWhiteBalance && !profile.supportsColorTemperature) return null
    val range = profile.colorTemperatureRange ?: IntRangeInfo(2000, 10000)
    if (range.min > range.max) return null
    return requestedKelvin.coerceIn(range.min, range.max)
  }

  /**
   * Resolves the physical sub-camera profile attributed to [cameraId] at [zoomRatio] when
   * [cameraId] is a logical multi-camera (e.g. on S25 logical `"0"`: `< 1.0×` -> ultrawide `"2"`,
   * `1.0×..<3.0×` -> main wide `"5"`, `>= 3.0×` -> `3×` tele `"6"`).
   */
  fun resolvePhysicalSubCameraForZoom(
      cameraId: String,
      zoomRatio: Float,
  ): LensCapabilityProfile? {
    val profile = current.profilesById[cameraId] ?: return null
    if (!profile.isLogicalMultiCamera || profile.physicalCameraIds.isEmpty()) return null
    val subProfiles = profile.physicalCameraIds.mapNotNull { current.profilesById[it] }
    if (subProfiles.isEmpty()) return null

    if (zoomRatio < 1.0f - ZOOM_EPSILON) {
      return findUltrawideSubCamera(profile, current.profilesById)
    }
    if (zoomRatio >= TELE_3X_ZOOM - ZOOM_EPSILON) {
      val logicalFocal = profile.focalLengthsMm.maxOrNull() ?: 0f
      val teleSub =
          subProfiles
              .filter { (it.focalLengthsMm.maxOrNull() ?: 0f) > logicalFocal + 0.2f }
              .maxByOrNull { it.focalLengthsMm.maxOrNull() ?: 0f }
      if (teleSub != null) return teleSub
    }
    // Default / 1x physical main wide sensor (focal length closest to logical primary)
    val logicalFocal = profile.focalLengthsMm.firstOrNull()
    return if (logicalFocal != null) {
      subProfiles.minByOrNull { sub ->
        val subFocal = sub.focalLengthsMm.firstOrNull() ?: Float.MAX_VALUE
        abs(subFocal - logicalFocal)
      }
    } else {
      subProfiles.firstOrNull { !it.isFixedFocus } ?: subProfiles.firstOrNull()
    }
  }

  /**
   * Determines whether focus is fixed for [cameraId] at [zoomRatio]. On logical multi-cameras
   * (such as S25 `cameraId=0`), zooming below `1.0×` switches to the ultrawide physical lens, which
   * may be fixed-focus (`minFocusDistance == 0.0f`).
   */
  fun isFixedFocusAtZoom(cameraId: String, zoomRatio: Float): Boolean {
    val profile = current.profilesById[cameraId] ?: return false
    if (profile.isFixedFocus) return true
    if (profile.isLogicalMultiCamera && zoomRatio < 1.0f - ZOOM_EPSILON) {
      val ultrawideSub = findUltrawideSubCamera(profile, current.profilesById)
      if (ultrawideSub != null) {
        return ultrawideSub.isFixedFocus
      }
    }
    return false
  }

  private fun toLensProfile(device: CameraDeviceCapability): LensCapabilityProfile {
    val zoomRange = device.manualSensor.zoomRatioRange ?: FloatRangeInfo(1.0f, 1.0f)
    val evRange = device.manualSensor.exposureCompensationRange ?: IntRangeInfo(0, 0)
    val evStep = device.manualSensor.exposureCompensationStep ?: 0.0
    val supportsEv = evRange.min < evRange.max && evStep > 0.0
    val minFocus = device.manualSensor.minimumFocusDistanceDiopters
    val hasAfMode = device.manualSensor.afModes.any { it != "OFF" }
    val isFixedFocus =
        when {
          minFocus != null && minFocus <= 0.0f -> true
          minFocus == null && !hasAfMode -> true
          else -> false
        }
    val hasFlash =
        device.hasFlashUnit ||
            device.manualSensor.aeModes.any {
              it == "ON_AUTO_FLASH" || it == "ON_ALWAYS_FLASH" || it == "ON_AUTO_FLASH_REDEYE"
            }

    val supportsOis =
        device.supportsOpticalStabilization ||
            device.manualSensor.opticalStabilizationModes.any { it == "ON" }

    return LensCapabilityProfile(
        cameraId = device.cameraId,
        lensFacing = device.lensFacing,
        listedInCameraIdList = device.listedInCameraIdList,
        isPhysicalOnly = device.isPhysicalOnly,
        isLogicalMultiCamera = device.isLogicalMultiCamera,
        physicalCameraIds = device.physicalCameraIds,
        focalLengthsMm = device.focalLengthsMm,
        aperturesFNumber = device.aperturesFNumber,
        zoomRatioRange = zoomRange,
        hasFlashUnit = hasFlash,
        supportsTorch = hasFlash,
        exposureCompensationRange = evRange,
        exposureCompensationStep = evStep,
        supportsExposureCompensation = supportsEv,
        minimumFocusDistanceDiopters = minFocus,
        isFixedFocus = isFixedFocus,
        supportsAutoFocus = !isFixedFocus && hasAfMode,
        supportsRaw = device.supportsRaw,
        supportsTenBitDynamicRange = device.supportsTenBitDynamicRange,
        supportedExtensions = device.cameraXExtensions.filter { it.supported }.map { it.mode },
        isoRange = device.manualSensor.isoRange,
        exposureTimeRangeNs = device.manualSensor.exposureTimeRangeNs,
        hyperfocalDistanceDiopters = device.manualSensor.hyperfocalDistanceDiopters,
        awbModes = device.manualSensor.awbModes,
        colorCorrectionModes = device.manualSensor.colorCorrectionModes,
        colorTemperatureRange = device.manualSensor.colorTemperatureRange,
        supportsManualSensor = device.supportsManualSensor,
        supportsManualWhiteBalance = device.manualSensor.supportsManualWhiteBalance,
        supportsColorTemperature = device.manualSensor.supportsColorTemperature,
        aeLockAvailable = device.manualSensor.aeLockAvailable,
        awbLockAvailable = device.manualSensor.awbLockAvailable,
        supportsOpticalStabilization = supportsOis,
        supportedStillFormats = device.supportedStillFormats,
        supportsHeif = device.supportsHeif || device.supportedStillFormats.contains("HEIC"),
        videoCapabilities = device.videoCapabilities,
    )
  }

  private fun selectPrimaryRearCamera(
      listedRear: List<LensCapabilityProfile>,
      rawDevices: List<CameraDeviceCapability>,
  ): LensCapabilityProfile? {
    if (listedRear.isEmpty()) return null
    val rawById = rawDevices.associateBy { it.cameraId }
    return listedRear.maxWithOrNull(
        compareBy<LensCapabilityProfile>(
            { it.isLogicalMultiCamera },
            { it.cameraId == "0" },
            { it.zoomRatioRange.max - it.zoomRatioRange.min },
            {
              val pixels = rawById[it.cameraId]?.pixelArraySize
              (pixels?.width ?: 0) * (pixels?.height ?: 0)
            },
        ),
    )
  }

  private fun selectPrimaryFrontCamera(
      listedFront: List<LensCapabilityProfile>,
      rawDevices: List<CameraDeviceCapability>,
  ): LensCapabilityProfile? {
    if (listedFront.isEmpty()) return null
    val rawById = rawDevices.associateBy { it.cameraId }
    return listedFront.maxWithOrNull(
        compareBy<LensCapabilityProfile>(
            {
              val pixels = rawById[it.cameraId]?.pixelArraySize
              (pixels?.width ?: 0) * (pixels?.height ?: 0)
            },
            { it.cameraId == "1" },
        ),
    )
  }

  private fun buildRearPresets(
      primary: LensCapabilityProfile,
      listedRear: List<LensCapabilityProfile>,
      allProfiles: Map<String, LensCapabilityProfile>,
  ): List<LensPreset> {
    val presets = mutableListOf<LensPreset>()
    val minZoom = primary.zoomRatioRange.min
    val maxZoom = primary.zoomRatioRange.max

    // 0.6x ultrawide preset: either via logical camera zoom < 1.0x or separate listed ultrawide
    if (minZoom <= ULTRAWIDE_ZOOM + 0.05f) {
      val ultrawideZoom = maxOf(ULTRAWIDE_ZOOM, minZoom)
      presets.add(
          LensPreset(
              id = PRESET_ULTRAWIDE,
              label = "0.6×",
              targetCameraId = primary.cameraId,
              zoomRatio = ultrawideZoom,
              lensFacing = "BACK",
              isDefault = false,
              isFixedFocus = isFixedFocusForUltrawide(primary, allProfiles),
          ),
      )
    } else {
      val primaryFocal = primary.focalLengthsMm.minOrNull()
      val separateUltrawide =
          listedRear.firstOrNull { candidate ->
            candidate.cameraId != primary.cameraId &&
                primaryFocal != null &&
                (candidate.focalLengthsMm.minOrNull() ?: Float.MAX_VALUE) < primaryFocal
          }
      if (separateUltrawide != null) {
        presets.add(
            LensPreset(
                id = PRESET_ULTRAWIDE,
                label = "0.6×",
                targetCameraId = separateUltrawide.cameraId,
                zoomRatio = 1.0f.coerceIn(
                    separateUltrawide.zoomRatioRange.min,
                    separateUltrawide.zoomRatioRange.max,
                ),
                lensFacing = "BACK",
                isDefault = false,
                isFixedFocus = separateUltrawide.isFixedFocus,
            ),
        )
      }
    }

    // 1x primary wide preset
    val wideZoom = 1.0f.coerceIn(minZoom, maxZoom)
    presets.add(
        LensPreset(
            id = PRESET_WIDE,
            label = "1×",
            targetCameraId = primary.cameraId,
            zoomRatio = wideZoom,
            lensFacing = "BACK",
            isDefault = true,
            isFixedFocus = primary.isFixedFocus,
        ),
    )

    // 3x telephoto preset when supported by the zoom range
    if (maxZoom >= TELE_3X_ZOOM - ZOOM_EPSILON) {
      presets.add(
          LensPreset(
              id = PRESET_TELE_3X,
              label = "3×",
              targetCameraId = primary.cameraId,
              zoomRatio = TELE_3X_ZOOM.coerceAtMost(maxZoom),
              lensFacing = "BACK",
              isDefault = false,
              isFixedFocus = false,
          ),
      )
    }

    return presets
  }

  private fun buildFrontPreset(frontPrimary: LensCapabilityProfile): LensPreset =
      LensPreset(
          id = PRESET_FRONT,
          label = "1×",
          targetCameraId = frontPrimary.cameraId,
          zoomRatio = 1.0f.coerceIn(
              frontPrimary.zoomRatioRange.min,
              frontPrimary.zoomRatioRange.max,
          ),
          lensFacing = "FRONT",
          isDefault = true,
          isFixedFocus = frontPrimary.isFixedFocus,
      )

  private fun isFixedFocusForUltrawide(
      primary: LensCapabilityProfile,
      allProfiles: Map<String, LensCapabilityProfile>,
  ): Boolean {
    if (primary.isFixedFocus) return true
    return findUltrawideSubCamera(primary, allProfiles)?.isFixedFocus ?: false
  }

  private fun findUltrawideSubCamera(
      logicalProfile: LensCapabilityProfile,
      allProfiles: Map<String, LensCapabilityProfile>,
  ): LensCapabilityProfile? {
    val subProfiles = logicalProfile.physicalCameraIds.mapNotNull { allProfiles[it] }
    if (subProfiles.isEmpty()) return null
    val logicalFocal = logicalProfile.focalLengthsMm.minOrNull()
    return subProfiles
        .filter { sub ->
          val subFocal = sub.focalLengthsMm.minOrNull()
          if (logicalFocal != null && subFocal != null) {
            subFocal < logicalFocal - 0.1f
          } else {
            abs((sub.minimumFocusDistanceDiopters ?: 0f)) <= 0.001f
          }
        }
        .minByOrNull { it.focalLengthsMm.minOrNull() ?: Float.MAX_VALUE }
  }

  companion object {
    const val PRESET_ULTRAWIDE = "ultrawide"
    const val PRESET_WIDE = "wide"
    const val PRESET_TELE_3X = "tele_3x"
    const val PRESET_FRONT = "front"

    private const val ULTRAWIDE_ZOOM = 0.6f
    private const val TELE_3X_ZOOM = 3.0f
    private const val ZOOM_EPSILON = 0.01f
  }
}
