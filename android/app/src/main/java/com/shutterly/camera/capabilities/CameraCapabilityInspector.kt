package com.shutterly.camera.capabilities

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.params.DynamicRangeProfiles
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Build
import android.util.Range
import android.util.Rational
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.DynamicRange
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Quality
import androidx.camera.video.Recorder
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine

/** Typed accessor over [CameraCharacteristics] for JVM-testable capability inspection. */
interface CameraCharacteristicsReader {
  fun lensFacing(): Int?

  fun hardwareLevel(): Int?

  fun physicalCameraIds(sdkInt: Int): List<String>

  fun availableCapabilities(): IntArray

  fun sensorOrientation(): Int

  fun availableFocalLengths(): List<Float>

  fun availableApertures(): List<Float>

  fun sensorPhysicalSizeMm(): List<Float>?

  fun pixelArraySize(): SizeInfo?

  fun activeArraySize(): SizeInfo?

  fun defaultStreamCapabilities(): List<FormatStreamCapabilities>

  fun maxResolutionStreamCapabilities(sdkInt: Int): List<FormatStreamCapabilities>

  fun manualSensorCapabilities(sdkInt: Int): ManualSensorCapabilities

  fun hasFlashUnit(): Boolean = false

  fun aeLockAvailable(): Boolean = false

  fun awbLockAvailable(): Boolean = false

  fun colorCorrectionModes(sdkInt: Int): List<String> = emptyList()

  fun colorTemperatureRange(sdkInt: Int): IntRangeInfo? = null

  fun aeTargetFpsRanges(): List<IntRangeInfo> = emptyList()

  fun videoOutputResolutions(): List<SizeInfo> = emptyList()

  fun highSpeedVideoFpsRanges(): List<IntRangeInfo> = emptyList()

  fun dynamicRangeProfiles(sdkInt: Int): List<String> = emptyList()

  fun recommendedTenBitDynamicRangeProfile(sdkInt: Int): String? = null
}

/** Abstraction over [CameraManager] for unit-testable capability inspection. */
interface CameraCharacteristicsSource {
  fun getCameraIdList(): List<String>

  fun getCameraCharacteristics(cameraId: String): CameraCharacteristicsReader
}

class AndroidCameraCharacteristicsSource(
    private val cameraManager: CameraManager,
) : CameraCharacteristicsSource {
  override fun getCameraIdList(): List<String> = cameraManager.cameraIdList.toList()

  override fun getCameraCharacteristics(cameraId: String): CameraCharacteristicsReader =
      AndroidCameraCharacteristicsReader(cameraManager.getCameraCharacteristics(cameraId))
}

class AndroidCameraCharacteristicsReader(
    private val characteristics: CameraCharacteristics,
) : CameraCharacteristicsReader {
  override fun lensFacing(): Int? = characteristics.get(CameraCharacteristics.LENS_FACING)

  override fun hardwareLevel(): Int? =
      characteristics.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)

  override fun physicalCameraIds(sdkInt: Int): List<String> {
    if (sdkInt < Build.VERSION_CODES.P) return emptyList()
    return try {
      characteristics.physicalCameraIds.toList().sorted()
    } catch (_: Throwable) {
      emptyList()
    }
  }

  override fun availableCapabilities(): IntArray =
      characteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)

  override fun sensorOrientation(): Int =
      characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0

  override fun availableFocalLengths(): List<Float> =
      characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList()
          ?: emptyList()

  override fun availableApertures(): List<Float> =
      characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.toList()
          ?: emptyList()

  override fun sensorPhysicalSizeMm(): List<Float>? =
      characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.let {
        listOf(it.width, it.height)
      }

  override fun pixelArraySize(): SizeInfo? =
      characteristics.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)?.toSizeInfo()

  override fun activeArraySize(): SizeInfo? =
      characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)?.let { rect ->
        Size(rect.width(), rect.height()).toSizeInfo()
      }

  override fun defaultStreamCapabilities(): List<FormatStreamCapabilities> =
      extractStreamCapabilities(
          characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP),
      )

  override fun maxResolutionStreamCapabilities(sdkInt: Int): List<FormatStreamCapabilities> {
    if (sdkInt < Build.VERSION_CODES.S) return emptyList()
    return extractStreamCapabilities(
        characteristics.get(
            CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION,
        ),
    )
  }

  override fun hasFlashUnit(): Boolean =
      characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true

  override fun aeLockAvailable(): Boolean =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        characteristics.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE) == true
      } else {
        false
      }

  override fun awbLockAvailable(): Boolean =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        characteristics.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE) == true
      } else {
        false
      }

  override fun colorCorrectionModes(sdkInt: Int): List<String> {
    if (sdkInt < CameraCapabilityInspector.SDK_ANDROID_16) return emptyList()
    return try {
      (characteristics.get(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_MODES) ?: IntArray(0))
          .map(CameraCapabilityInspector::colorCorrectionModeName)
          .distinct()
    } catch (_: Throwable) {
      emptyList()
    }
  }

  override fun colorTemperatureRange(sdkInt: Int): IntRangeInfo? {
    if (sdkInt < CameraCapabilityInspector.SDK_ANDROID_16) return null
    return try {
      characteristics
          .get(CameraCharacteristics.COLOR_CORRECTION_COLOR_TEMPERATURE_RANGE)
          ?.toIntRangeInfo()
    } catch (_: Throwable) {
      null
    }
  }

  override fun aeTargetFpsRanges(): List<IntRangeInfo> =
      (characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
              ?: emptyArray())
          .map { it.toIntRangeInfo() }
          .distinct()
          .sortedWith(compareBy<IntRangeInfo> { it.max }.thenBy { it.min })

  override fun videoOutputResolutions(): List<SizeInfo> {
    val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return emptyList()
    return (map.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty())
        .sortedByDescending { it.width.toLong() * it.height.toLong() }
        .map { it.toSizeInfo() }
  }

  override fun highSpeedVideoFpsRanges(): List<IntRangeInfo> {
    val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return emptyList()
    return try {
      map.highSpeedVideoFpsRanges
          ?.map { it.toIntRangeInfo() }
          ?.distinct()
          ?.sortedWith(compareBy<IntRangeInfo> { it.max }.thenBy { it.min })
          .orEmpty()
    } catch (_: Throwable) {
      emptyList()
    }
  }

  override fun dynamicRangeProfiles(sdkInt: Int): List<String> {
    if (sdkInt < Build.VERSION_CODES.TIRAMISU) return emptyList()
    return try {
      val profiles =
          characteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES)
              ?: return emptyList()
      profiles.supportedProfiles.map(CameraCapabilityInspector::dynamicRangeProfileName).distinct()
    } catch (_: Throwable) {
      emptyList()
    }
  }

  override fun recommendedTenBitDynamicRangeProfile(sdkInt: Int): String? {
    if (sdkInt < Build.VERSION_CODES.TIRAMISU) return null
    return try {
      val profile =
          characteristics.get(
              CameraCharacteristics.REQUEST_RECOMMENDED_TEN_BIT_DYNAMIC_RANGE_PROFILE,
          ) ?: return null
      CameraCapabilityInspector.dynamicRangeProfileName(profile)
    } catch (_: Throwable) {
      null
    }
  }

  override fun manualSensorCapabilities(sdkInt: Int): ManualSensorCapabilities {
    val isoRange =
        characteristics.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.toIntRangeInfo()
    val exposureRange =
        characteristics
            .get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            ?.toLongRangeInfo()
    val maxAnalogIso = characteristics.get(CameraCharacteristics.SENSOR_MAX_ANALOG_SENSITIVITY)
    val focusCalibration =
        CameraCapabilityInspector.focusCalibrationName(
            characteristics.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION),
        )
    val minFocusDistance =
        characteristics.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
    val hyperfocalDistance =
        characteristics.get(CameraCharacteristics.LENS_INFO_HYPERFOCAL_DISTANCE)
    val aeCompRange =
        characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)?.toIntRangeInfo()
    val aeCompStep =
        characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toDoubleSafe()
    val zoomRange =
        if (sdkInt >= Build.VERSION_CODES.R) {
          characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.toFloatRangeInfo()
        } else {
          null
        }

    val aeModes =
        (characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES) ?: IntArray(0))
            .map(CameraCapabilityInspector::aeModeName)
    val afModes =
        (characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0))
            .map(CameraCapabilityInspector::afModeName)
    val awbModes =
        (characteristics.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES) ?: IntArray(0))
            .map(CameraCapabilityInspector::awbModeName)
    val oisModes =
        (characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                ?: IntArray(0))
            .map(CameraCapabilityInspector::oisModeName)
    val videoStabModes =
        (characteristics.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                ?: IntArray(0))
            .map(CameraCapabilityInspector::videoStabilizationModeName)
    val ccModes = colorCorrectionModes(sdkInt)
    val tempRange = colorTemperatureRange(sdkInt)
    val aeLock = aeLockAvailable()
    val awbLock = awbLockAvailable()
    val fpsRanges = aeTargetFpsRanges()
    val supportsManualPostProcessing =
        availableCapabilities()
            .contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING)
    val supportsManualWb =
        awbModes.contains("OFF") ||
            supportsManualPostProcessing ||
            ccModes.contains("CCT") ||
            ccModes.contains("TRANSFORM_MATRIX")
    val supportsCct = ccModes.contains("CCT") || supportsManualWb

    return ManualSensorCapabilities(
        isoRange = isoRange,
        exposureTimeRangeNs = exposureRange,
        maxAnalogSensitivity = maxAnalogIso,
        focusDistanceCalibration = focusCalibration,
        minimumFocusDistanceDiopters = minFocusDistance,
        hyperfocalDistanceDiopters = hyperfocalDistance,
        exposureCompensationRange = aeCompRange,
        exposureCompensationStep = aeCompStep,
        zoomRatioRange = zoomRange,
        aeModes = aeModes,
        afModes = afModes,
        awbModes = awbModes,
        opticalStabilizationModes = oisModes,
        videoStabilizationModes = videoStabModes,
        colorCorrectionModes = ccModes,
        colorTemperatureRange =
            tempRange
                ?: if (supportsManualWb) CameraCapabilityInspector.DEFAULT_COLOR_TEMP_RANGE else null,
        aeLockAvailable = aeLock,
        awbLockAvailable = awbLock,
        aeTargetFpsRanges = fpsRanges,
        supportsManualWhiteBalance = supportsManualWb,
        supportsColorTemperature = supportsCct,
    )
  }

  private fun extractStreamCapabilities(
      map: StreamConfigurationMap?,
  ): List<FormatStreamCapabilities> {
    if (map == null) return emptyList()
    val formats = linkedSetOf<Int>()
    formats.addAll(map.outputFormats.toList())

    val result = mutableListOf<FormatStreamCapabilities>()
    for (formatCode in formats) {
      val sizes =
          if (formatCode == ImageFormat.PRIVATE) {
            (map.getOutputSizes(SurfaceTexture::class.java) ?: map.getOutputSizes(formatCode))
                ?.toList()
                .orEmpty()
          } else {
            map.getOutputSizes(formatCode)?.toList().orEmpty()
          }
      val highResSizes = map.getHighResolutionOutputSizes(formatCode)?.toList().orEmpty()
      if (sizes.isEmpty() && highResSizes.isEmpty()) continue

      val sortedSizes = sizes.sortedByDescending { it.width.toLong() * it.height.toLong() }
      val sortedHighRes = highResSizes.sortedByDescending { it.width.toLong() * it.height.toLong() }

      val allResolutions = sortedSizes.map { it.toSizeInfo() }

      result.add(
          FormatStreamCapabilities(
              formatCode = formatCode,
              formatName = CameraCapabilityInspector.formatName(formatCode),
              outputCount = sortedSizes.size,
              maxResolution = sortedSizes.firstOrNull()?.toSizeInfo(),
              minResolution = sortedSizes.lastOrNull()?.toSizeInfo(),
              highResolutionCount = sortedHighRes.size,
              maxHighResolution = sortedHighRes.firstOrNull()?.toSizeInfo(),
              sampleResolutions =
                  allResolutions.take(CameraCapabilityInspector.MAX_SAMPLE_RESOLUTIONS),
              resolutions = allResolutions,
          ),
      )
    }
    return result
  }

  private fun Size.toSizeInfo(): SizeInfo {
    val mp = ((width.toDouble() * height.toDouble()) / 1_000_000.0 * 100.0).roundToInt() / 100.0
    return SizeInfo(width = width, height = height, megapixels = mp)
  }

  private fun Range<Int>.toIntRangeInfo(): IntRangeInfo = IntRangeInfo(min = lower, max = upper)

  private fun Range<Long>.toLongRangeInfo(): LongRangeInfo = LongRangeInfo(min = lower, max = upper)

  private fun Range<Float>.toFloatRangeInfo(): FloatRangeInfo =
      FloatRangeInfo(min = lower, max = upper)

  private fun Rational.toDoubleSafe(): Double? =
      if (denominator == 0) null else numerator.toDouble() / denominator.toDouble()
}

/** Video encoder codec capabilities discovered on the device. */
data class VideoCodecProbeResult(
    val supportedCodecs: List<String> = emptyList(),
    val supportsTenBitHevc: Boolean = false,
)

interface VideoCodecProber {
  fun probe(): VideoCodecProbeResult
}

class AndroidVideoCodecProber : VideoCodecProber {
  override fun probe(): VideoCodecProbeResult {
    return try {
      val codecs = linkedSetOf<String>()
      var tenBitHevc = false
      val codecInfos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
      for (info in codecInfos) {
        if (!info.isEncoder) continue
        for (type in info.supportedTypes) {
          when (type.lowercase()) {
            "video/avc" -> codecs.add("H264")
            "video/hevc" -> {
              codecs.add("HEVC")
              val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull()
              val profiles = caps?.profileLevels.orEmpty()
              if (profiles.any {
                it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
              }) {
                tenBitHevc = true
              }
            }
            "video/av01" -> codecs.add("AV1")
            "video/x-vnd.on2.vp9" -> codecs.add("VP9")
          }
        }
      }
      VideoCodecProbeResult(
          supportedCodecs = codecs.toList(),
          supportsTenBitHevc = tenBitHevc,
      )
    } catch (_: Throwable) {
      VideoCodecProbeResult()
    }
  }
}

/** HEIC/HEIF platform still image encoder capabilities discovered on the device. */
data class HeifCapabilityProbeResult(
    val supportsHeifEncoding: Boolean = false,
    val encoderName: String? = null,
)

interface HeifCodecProber {
  fun probe(sdkInt: Int): HeifCapabilityProbeResult
}

class AndroidHeifCodecProber : HeifCodecProber {
  override fun probe(sdkInt: Int): HeifCapabilityProbeResult {
    if (sdkInt < Build.VERSION_CODES.P) {
      return HeifCapabilityProbeResult(supportsHeifEncoding = false)
    }
    return try {
      val codecInfos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos ?: return HeifCapabilityProbeResult()
      for (info in codecInfos) {
        if (!info.isEncoder) continue
        if (info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC, ignoreCase = true) }) {
          return HeifCapabilityProbeResult(
              supportsHeifEncoding = true,
              encoderName = info.name,
          )
        }
      }
      HeifCapabilityProbeResult(supportsHeifEncoding = false)
    } catch (_: Throwable) {
      HeifCapabilityProbeResult(supportsHeifEncoding = false)
    }
  }
}

/** CameraX video capabilities discovered per listed camera ID. */
data class CameraXVideoProbeInfo(
    val supportedQualities: List<String> = emptyList(),
    val supportedDynamicRanges: List<String> = emptyList(),
    val isStabilizationSupported: Boolean = false,
)

/** Result of probing CameraX provider and vendor ExtensionsManager support per camera ID. */
data class CameraXExtensionProbeResult(
    val cameraXAvailable: Boolean,
    val extensionsAvailable: Boolean,
    val extensionsByCameraId: Map<String, List<CameraExtensionStatus>>,
    val errorMessage: String? = null,
    val videoByCameraId: Map<String, CameraXVideoProbeInfo> = emptyMap(),
)

interface CameraXExtensionProber {
  suspend fun probe(): CameraXExtensionProbeResult
}

/** Probes CameraX [ProcessCameraProvider], [ExtensionsManager], and [Recorder.getVideoCapabilities]. */
class AndroidCameraXExtensionProber(
    private val context: Context,
    private val executor: Executor = Executors.newSingleThreadExecutor(),
) : CameraXExtensionProber {

  @OptIn(ExperimentalCamera2Interop::class)
  override suspend fun probe(): CameraXExtensionProbeResult {
    return try {
      val cameraProvider = ProcessCameraProvider.getInstance(context).await(executor)
      val videoByCameraId = linkedMapOf<String, CameraXVideoProbeInfo>()
      for (cameraInfo in cameraProvider.availableCameraInfos) {
        val cameraId = Camera2CameraInfo.from(cameraInfo).cameraId
        videoByCameraId[cameraId] = probeCameraXVideo(cameraInfo)
      }

      val extensionsManager =
          try {
            ExtensionsManager.getInstanceAsync(context, cameraProvider).await(executor)
          } catch (t: Throwable) {
            return CameraXExtensionProbeResult(
                cameraXAvailable = true,
                extensionsAvailable = false,
                extensionsByCameraId = emptyMap(),
                errorMessage = "ExtensionsManager unavailable: ${t.message ?: t.javaClass.simpleName}",
                videoByCameraId = videoByCameraId,
            )
          }

      val extensionsByCameraId = linkedMapOf<String, List<CameraExtensionStatus>>()
      for (cameraInfo in cameraProvider.availableCameraInfos) {
        val cameraId = Camera2CameraInfo.from(cameraInfo).cameraId
        val selector = cameraInfo.cameraSelector
        val statuses =
            EXTENSION_MODES.map { (modeCode, modeName) ->
              val supported =
                  try {
                    extensionsManager.isExtensionAvailable(selector, modeCode)
                  } catch (_: Throwable) {
                    false
                  }
              CameraExtensionStatus(mode = modeName, modeCode = modeCode, supported = supported)
            }
        extensionsByCameraId[cameraId] = statuses
      }

      CameraXExtensionProbeResult(
          cameraXAvailable = true,
          extensionsAvailable = true,
          extensionsByCameraId = extensionsByCameraId,
          videoByCameraId = videoByCameraId,
      )
    } catch (t: Throwable) {
      CameraXExtensionProbeResult(
          cameraXAvailable = false,
          extensionsAvailable = false,
          extensionsByCameraId = emptyMap(),
          errorMessage = "CameraX provider unavailable: ${t.message ?: t.javaClass.simpleName}",
      )
    }
  }

  private fun probeCameraXVideo(cameraInfo: androidx.camera.core.CameraInfo): CameraXVideoProbeInfo {
    return try {
      val videoCaps = Recorder.getVideoCapabilities(cameraInfo)
      val qualities =
          videoCaps.getSupportedQualities(DynamicRange.SDR).mapNotNull { quality ->
            when (quality) {
              Quality.UHD -> "UHD"
              Quality.FHD -> "FHD"
              Quality.HD -> "HD"
              Quality.SD -> "SD"
              else -> null
            }
          }
      val dynamicRanges =
          videoCaps.supportedDynamicRanges.map { dr ->
            when (dr) {
              DynamicRange.SDR -> "SDR"
              DynamicRange.HLG_10_BIT -> "HLG10"
              DynamicRange.HDR10_10_BIT -> "HDR10"
              DynamicRange.HDR10_PLUS_10_BIT -> "HDR10_PLUS"
              DynamicRange.DOLBY_VISION_10_BIT -> "DOLBY_VISION_10B"
              DynamicRange.DOLBY_VISION_8_BIT -> "DOLBY_VISION_8B"
              else -> dr.toString()
            }
          }
      CameraXVideoProbeInfo(
          supportedQualities = qualities.distinct(),
          supportedDynamicRanges = dynamicRanges.distinct(),
          isStabilizationSupported = videoCaps.isStabilizationSupported,
      )
    } catch (_: Throwable) {
      CameraXVideoProbeInfo()
    }
  }

  private suspend fun <T> ListenableFuture<T>.await(executor: Executor): T =
      suspendCancellableCoroutine { continuation ->
        addListener(
            {
              try {
                continuation.resume(get())
              } catch (t: Throwable) {
                continuation.resumeWithException(t.cause ?: t)
              }
            },
            executor,
        )
      }

  companion object {
    val EXTENSION_MODES: List<Pair<Int, String>> =
        listOf(
            ExtensionMode.AUTO to "AUTO",
            ExtensionMode.BOKEH to "BOKEH",
            ExtensionMode.HDR to "HDR",
            ExtensionMode.NIGHT to "NIGHT",
            ExtensionMode.FACE_RETOUCH to "FACE_RETOUCH",
        )
  }
}

/**
 * Inspects all logical and physical cameras via Camera2 [CameraManager] and CameraX
 * [ExtensionsManager], producing a structured [CameraCapabilityMatrixSnapshot].
 */
class CameraCapabilityInspector(
    private val characteristicsSource: CameraCharacteristicsSource,
    private val extensionProber: CameraXExtensionProber? = null,
    private val videoCodecProber: VideoCodecProber = AndroidVideoCodecProber(),
    private val heifCodecProber: HeifCodecProber = AndroidHeifCodecProber(),
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
    private val manufacturerProvider: () -> String = { Build.MANUFACTURER.orEmpty() },
    private val modelProvider: () -> String = { Build.MODEL.orEmpty() },
) {

  suspend fun inspect(): CameraCapabilityMatrixSnapshot {
    val listedIds = characteristicsSource.getCameraIdList()
    val listedSet = listedIds.toSet()
    val sdkInt = sdkIntProvider()

    val characteristicsCache = linkedMapOf<String, CameraCharacteristicsReader>()
    val parentLogicalMap = linkedMapOf<String, MutableList<String>>()
    val errorById = linkedMapOf<String, String>()

    for (cameraId in listedIds) {
      try {
        val reader = characteristicsSource.getCameraCharacteristics(cameraId)
        characteristicsCache[cameraId] = reader
        val physicalIds = reader.physicalCameraIds(sdkInt)
        for (physicalId in physicalIds) {
          parentLogicalMap.getOrPut(physicalId) { mutableListOf() }.add(cameraId)
        }
      } catch (t: Throwable) {
        errorById[cameraId] = t.message ?: t.javaClass.simpleName
      }
    }

    // Discover physical sub-cameras that are not in cameraIdList
    val allIds = linkedSetOf<String>()
    allIds.addAll(listedIds)
    allIds.addAll(parentLogicalMap.keys)

    for (cameraId in allIds) {
      if (!characteristicsCache.containsKey(cameraId) && !errorById.containsKey(cameraId)) {
        try {
          characteristicsCache[cameraId] = characteristicsSource.getCameraCharacteristics(cameraId)
        } catch (t: Throwable) {
          errorById[cameraId] = t.message ?: t.javaClass.simpleName
        }
      }
    }

    val extensionProbe = extensionProber?.probe()
    val codecProbe = videoCodecProber.probe()
    val heifProbe = heifCodecProber.probe(sdkInt)

    val initialCameras =
        allIds.map { cameraId ->
          val reader = characteristicsCache[cameraId]
          val isListed = listedSet.contains(cameraId)
          val parents = parentLogicalMap[cameraId].orEmpty().distinct()
          val extensions = extensionProbe?.extensionsByCameraId?.get(cameraId).orEmpty()
          val cameraXVideo = extensionProbe?.videoByCameraId?.get(cameraId)
          if (reader == null) {
            emptyErrorCapability(
                cameraId = cameraId,
                listedInCameraIdList = isListed,
                parentLogicalIds = parents,
                extensions = extensions,
                error = errorById[cameraId] ?: "Failed to read CameraCharacteristics",
            )
          } else {
            mapCameraCharacteristics(
                cameraId = cameraId,
                reader = reader,
                sdkInt = sdkInt,
                listedInCameraIdList = isListed,
                parentLogicalIds = parents,
                extensions = extensions,
                cameraXVideo = cameraXVideo,
                codecProbe = codecProbe,
                heifProbe = heifProbe,
            )
          }
        }

    // Resolve OIS across physical sub-cameras (e.g. logical "0" inheriting OIS from physical "5"/"6")
    val byId = initialCameras.associateBy { it.cameraId }
    val cameras =
        initialCameras.map { device ->
          val directOis = device.manualSensor.opticalStabilizationModes.any { it == "ON" }
          val oisPhysicalIds =
              device.physicalCameraIds.filter { subId ->
                byId[subId]?.manualSensor?.opticalStabilizationModes?.any { it == "ON" } == true
              }
          val supportsOis = directOis || oisPhysicalIds.isNotEmpty()
          val updatedVideo =
              device.videoCapabilities?.copy(
                  supportsOpticalStabilization = supportsOis,
              )
          device.copy(
              supportsOpticalStabilization = supportsOis,
              oisSupportedPhysicalCameraIds = oisPhysicalIds,
              videoCapabilities = updatedVideo,
          )
        }

    return CameraCapabilityMatrixSnapshot(
        generatedAtMs = nowMs(),
        deviceManufacturer = manufacturerProvider(),
        deviceModel = modelProvider(),
        sdkInt = sdkInt,
        logicalCameraIdCount = listedIds.size,
        totalEnumeratedCameraCount = cameras.size,
        cameraXAvailable = extensionProbe?.cameraXAvailable ?: false,
        cameraXExtensionsAvailable = extensionProbe?.extensionsAvailable ?: false,
        cameraXError = extensionProbe?.errorMessage,
        cameras = cameras,
    )
  }

  private fun mapCameraCharacteristics(
      cameraId: String,
      reader: CameraCharacteristicsReader,
      sdkInt: Int,
      listedInCameraIdList: Boolean,
      parentLogicalIds: List<String>,
      extensions: List<CameraExtensionStatus>,
      cameraXVideo: CameraXVideoProbeInfo?,
      codecProbe: VideoCodecProbeResult,
      heifProbe: HeifCapabilityProbeResult,
  ): CameraDeviceCapability {
    val capabilitiesRaw = reader.availableCapabilities()
    val capabilityNames = capabilitiesRaw.map(::capabilityName).distinct()
    val capabilitySet = capabilitiesRaw.toSet()

    val physicalIds = reader.physicalCameraIds(sdkInt)
    val lensFacing = lensFacingName(reader.lensFacing())
    val hardwareLevel = hardwareLevelName(reader.hardwareLevel())
    val sensorOrientation = reader.sensorOrientation()
    val focalLengths = reader.availableFocalLengths()
    val apertures = reader.availableApertures()
    val sensorPhysicalSize = reader.sensorPhysicalSizeMm()
    val pixelArraySize = reader.pixelArraySize()
    val activeArraySize = reader.activeArraySize()

    val streamCapabilities = reader.defaultStreamCapabilities()
    val maxResStreamCapabilities = reader.maxResolutionStreamCapabilities(sdkInt)
    val manualSensor = reader.manualSensorCapabilities(sdkInt)
    val hasFlashUnit = reader.hasFlashUnit()
    val supportsTenBit =
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
          capabilitySet.contains(
              CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT,
          )
        } else {
          false
        }
    val rawStillFormats =
        streamCapabilities
            .map { it.formatName }
            .filter { STILL_FORMAT_NAMES.contains(it) }
            .distinct()
    val canCaptureJpeg = rawStillFormats.contains("JPEG")
    val supportsHeif =
        rawStillFormats.contains("HEIC") || (heifProbe.supportsHeifEncoding && canCaptureJpeg)
    val supportedStillFormats =
        if (supportsHeif && !rawStillFormats.contains("HEIC")) {
          rawStillFormats + "HEIC"
        } else {
          rawStillFormats
        }

    val videoResolutions = reader.videoOutputResolutions()
    val highSpeedFps = reader.highSpeedVideoFpsRanges()
    val characteristicsDynamicRanges = reader.dynamicRangeProfiles(sdkInt)
    val recommendedTenBit = reader.recommendedTenBitDynamicRangeProfile(sdkInt)
    val fpsRanges = manualSensor.aeTargetFpsRanges
    val derivedFrameRates =
        (fpsRanges + highSpeedFps)
            .filter { it.max > 0 }
            .flatMap { range ->
              if (range.min == range.max) listOf(range.max) else listOf(range.min, range.max)
            }
            .filter { it >= 15 }
            .distinct()
            .sorted()
    val mergedQualities =
        cameraXVideo?.supportedQualities?.takeIf { it.isNotEmpty() }
            ?: inferQualitiesFromResolutions(videoResolutions)
    val mergedDynamicRanges =
        (characteristicsDynamicRanges + cameraXVideo?.supportedDynamicRanges.orEmpty()).distinct()
    val supportsTenBitHdr =
        supportsTenBit ||
            mergedDynamicRanges.any { it != "STANDARD" && it != "SDR" } ||
            (codecProbe.supportsTenBitHevc && supportsTenBit)
    val supportsVideoStab =
        (cameraXVideo?.isStabilizationSupported == true) ||
            manualSensor.videoStabilizationModes.any { it != "OFF" }
    val videoSummary =
        VideoCapabilitiesSummary(
            supportedQualities = mergedQualities,
            supportedResolutions = videoResolutions,
            aeTargetFpsRanges = fpsRanges,
            supportedFrameRates = derivedFrameRates,
            highSpeedFpsRanges = highSpeedFps,
            stabilizationModes = manualSensor.videoStabilizationModes,
            supportsVideoStabilization = supportsVideoStab,
            supportsOpticalStabilization =
                manualSensor.opticalStabilizationModes.any { it == "ON" },
            supportedCodecs = codecProbe.supportedCodecs,
            supportedDynamicRangeProfiles = mergedDynamicRanges,
            supportsTenBitHdr = supportsTenBitHdr,
            recommendedTenBitProfile = recommendedTenBit,
        )

    return CameraDeviceCapability(
        cameraId = cameraId,
        listedInCameraIdList = listedInCameraIdList,
        isPhysicalOnly = !listedInCameraIdList && parentLogicalIds.isNotEmpty(),
        parentLogicalIds = parentLogicalIds,
        lensFacing = lensFacing,
        hardwareLevel = hardwareLevel,
        isLogicalMultiCamera =
            capabilitySet.contains(
                CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA,
            ) || physicalIds.isNotEmpty(),
        physicalCameraIds = physicalIds,
        sensorOrientation = sensorOrientation,
        focalLengthsMm = focalLengths,
        aperturesFNumber = apertures,
        sensorPhysicalSizeMm = sensorPhysicalSize,
        pixelArraySize = pixelArraySize,
        activeArraySize = activeArraySize,
        capabilities = capabilityNames,
        supportsRaw = capabilitySet.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW),
        supportsManualSensor =
            capabilitySet.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR),
        supportsManualPostProcessing =
            capabilitySet.contains(
                CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING,
            ),
        supportsReadSensorSettings =
            capabilitySet.contains(
                CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_READ_SENSOR_SETTINGS,
            ),
        supportsBurstCapture =
            capabilitySet.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE),
        supportsTenBitDynamicRange = supportsTenBit,
        supportsUltraHighResolution =
            if (sdkInt >= Build.VERSION_CODES.S) {
              capabilitySet.contains(
                  CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR,
              )
            } else {
              false
            },
        streamCapabilities = streamCapabilities,
        maxResolutionStreamCapabilities = maxResStreamCapabilities,
        manualSensor = manualSensor,
        cameraXExtensions = extensions,
        hasFlashUnit = hasFlashUnit,
        supportedStillFormats = supportedStillFormats,
        supportsHeif = supportsHeif,
        videoCapabilities = videoSummary,
    )
  }

  private fun inferQualitiesFromResolutions(resolutions: List<SizeInfo>): List<String> {
    if (resolutions.isEmpty()) return emptyList()
    val qualities = linkedSetOf<String>()
    for (size in resolutions) {
      val shortSide = minOf(size.width, size.height)
      val longSide = maxOf(size.width, size.height)
      when {
        shortSide >= 4320 || longSide >= 7680 -> qualities.add("8K")
        shortSide >= 2160 || longSide >= 3840 -> qualities.add("UHD")
        shortSide >= 1080 || longSide >= 1920 -> qualities.add("FHD")
        shortSide >= 720 || longSide >= 1280 -> qualities.add("HD")
        shortSide >= 480 -> qualities.add("SD")
      }
    }
    return qualities.toList()
  }

  private fun emptyErrorCapability(
      cameraId: String,
      listedInCameraIdList: Boolean,
      parentLogicalIds: List<String>,
      extensions: List<CameraExtensionStatus>,
      error: String,
  ): CameraDeviceCapability =
      CameraDeviceCapability(
          cameraId = cameraId,
          listedInCameraIdList = listedInCameraIdList,
          isPhysicalOnly = !listedInCameraIdList && parentLogicalIds.isNotEmpty(),
          parentLogicalIds = parentLogicalIds,
          lensFacing = "UNKNOWN",
          hardwareLevel = "UNKNOWN",
          isLogicalMultiCamera = false,
          physicalCameraIds = emptyList(),
          sensorOrientation = 0,
          focalLengthsMm = emptyList(),
          aperturesFNumber = emptyList(),
          sensorPhysicalSizeMm = null,
          pixelArraySize = null,
          activeArraySize = null,
          capabilities = emptyList(),
          supportsRaw = false,
          supportsManualSensor = false,
          supportsManualPostProcessing = false,
          supportsReadSensorSettings = false,
          supportsBurstCapture = false,
          supportsTenBitDynamicRange = false,
          supportsUltraHighResolution = false,
          streamCapabilities = emptyList(),
          maxResolutionStreamCapabilities = emptyList(),
          manualSensor =
              ManualSensorCapabilities(
                  isoRange = null,
                  exposureTimeRangeNs = null,
                  maxAnalogSensitivity = null,
                  focusDistanceCalibration = "UNKNOWN",
                  minimumFocusDistanceDiopters = null,
                  hyperfocalDistanceDiopters = null,
                  exposureCompensationRange = null,
                  exposureCompensationStep = null,
                  zoomRatioRange = null,
                  aeModes = emptyList(),
                  afModes = emptyList(),
                  awbModes = emptyList(),
                  opticalStabilizationModes = emptyList(),
                  videoStabilizationModes = emptyList(),
              ),
          cameraXExtensions = extensions,
          inspectionError = error,
      )

  companion object {
    internal const val MAX_SAMPLE_RESOLUTIONS = 6
    internal const val SDK_ANDROID_16 = 36
    internal val DEFAULT_COLOR_TEMP_RANGE = IntRangeInfo(2000, 10000)
    internal val STILL_FORMAT_NAMES =
        setOf("JPEG", "RAW_SENSOR", "RAW10", "RAW12", "RAW_PRIVATE", "HEIC", "JPEG_R")

    fun lensFacingName(facing: Int?): String =
        when (facing) {
          CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
          CameraCharacteristics.LENS_FACING_BACK -> "BACK"
          CameraCharacteristics.LENS_FACING_EXTERNAL -> "EXTERNAL"
          else -> "UNKNOWN"
        }

    fun hardwareLevelName(level: Int?): String =
        when (level) {
          CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
          CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
          CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
          CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
          CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
          else -> "UNKNOWN"
        }

    fun focusCalibrationName(calibration: Int?): String =
        when (calibration) {
          CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED -> "UNCALIBRATED"
          CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_APPROXIMATE -> "APPROXIMATE"
          CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_CALIBRATED -> "CALIBRATED"
          else -> "UNKNOWN"
        }

    fun capabilityName(code: Int): String =
        when (code) {
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE ->
              "BACKWARD_COMPATIBLE"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "MANUAL_SENSOR"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING ->
              "MANUAL_POST_PROCESSING"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING ->
              "PRIVATE_REPROCESSING"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_READ_SENSOR_SETTINGS ->
              "READ_SENSOR_SETTINGS"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE -> "BURST_CAPTURE"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING -> "YUV_REPROCESSING"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT -> "DEPTH_OUTPUT"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO ->
              "CONSTRAINED_HIGH_SPEED_VIDEO"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MOTION_TRACKING -> "MOTION_TRACKING"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA ->
              "LOGICAL_MULTI_CAMERA"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME -> "MONOCHROME"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SECURE_IMAGE_DATA -> "SECURE_IMAGE_DATA"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SYSTEM_CAMERA -> "SYSTEM_CAMERA"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_OFFLINE_PROCESSING -> "OFFLINE_PROCESSING"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR ->
              "ULTRA_HIGH_RESOLUTION_SENSOR"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_REMOSAIC_REPROCESSING ->
              "REMOSAIC_REPROCESSING"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT ->
              "DYNAMIC_RANGE_TEN_BIT"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_STREAM_USE_CASE -> "STREAM_USE_CASE"
          CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_COLOR_SPACE_PROFILES ->
              "COLOR_SPACE_PROFILES"
          else -> "CAPABILITY_$code"
        }

    fun formatName(formatCode: Int): String =
        when (formatCode) {
          ImageFormat.JPEG -> "JPEG"
          ImageFormat.YUV_420_888 -> "YUV_420_888"
          ImageFormat.RAW_SENSOR -> "RAW_SENSOR"
          ImageFormat.RAW_PRIVATE -> "RAW_PRIVATE"
          ImageFormat.RAW10 -> "RAW10"
          ImageFormat.RAW12 -> "RAW12"
          ImageFormat.PRIVATE -> "PRIVATE"
          ImageFormat.DEPTH16 -> "DEPTH16"
          ImageFormat.DEPTH_POINT_CLOUD -> "DEPTH_POINT_CLOUD"
          ImageFormat.HEIC -> "HEIC"
          ImageFormat.DEPTH_JPEG -> "DEPTH_JPEG"
          ImageFormat.JPEG_R -> "JPEG_R"
          ImageFormat.Y8 -> "Y8"
          else -> "FORMAT_0x${formatCode.toString(16).uppercase()}"
        }

    internal fun aeModeName(mode: Int): String =
        when (mode) {
          CameraMetadata.CONTROL_AE_MODE_OFF -> "OFF"
          CameraMetadata.CONTROL_AE_MODE_ON -> "ON"
          CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH -> "ON_AUTO_FLASH"
          CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH -> "ON_ALWAYS_FLASH"
          CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH_REDEYE -> "ON_AUTO_FLASH_REDEYE"
          CameraMetadata.CONTROL_AE_MODE_ON_EXTERNAL_FLASH -> "ON_EXTERNAL_FLASH"
          CameraMetadata.CONTROL_AE_MODE_ON_LOW_LIGHT_BOOST_BRIGHTNESS_PRIORITY ->
              "LOW_LIGHT_BOOST"
          else -> "AE_$mode"
        }

    internal fun afModeName(mode: Int): String =
        when (mode) {
          CameraMetadata.CONTROL_AF_MODE_OFF -> "OFF"
          CameraMetadata.CONTROL_AF_MODE_AUTO -> "AUTO"
          CameraMetadata.CONTROL_AF_MODE_MACRO -> "MACRO"
          CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO -> "CONTINUOUS_VIDEO"
          CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE -> "CONTINUOUS_PICTURE"
          CameraMetadata.CONTROL_AF_MODE_EDOF -> "EDOF"
          else -> "AF_$mode"
        }

    internal fun awbModeName(mode: Int): String =
        when (mode) {
          CameraMetadata.CONTROL_AWB_MODE_OFF -> "OFF"
          CameraMetadata.CONTROL_AWB_MODE_AUTO -> "AUTO"
          CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT -> "INCANDESCENT"
          CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT -> "FLUORESCENT"
          CameraMetadata.CONTROL_AWB_MODE_WARM_FLUORESCENT -> "WARM_FLUORESCENT"
          CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT -> "DAYLIGHT"
          CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> "CLOUDY_DAYLIGHT"
          CameraMetadata.CONTROL_AWB_MODE_TWILIGHT -> "TWILIGHT"
          CameraMetadata.CONTROL_AWB_MODE_SHADE -> "SHADE"
          else -> "AWB_$mode"
        }

    internal fun oisModeName(mode: Int): String =
        when (mode) {
          CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF -> "OFF"
          CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON -> "ON"
          else -> "OIS_$mode"
        }

    internal fun videoStabilizationModeName(mode: Int): String =
        when (mode) {
          CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF -> "OFF"
          CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON -> "ON"
          CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION ->
              "PREVIEW_STABILIZATION"
          else -> "VSTAB_$mode"
        }

    internal fun colorCorrectionModeName(mode: Int): String =
        when (mode) {
          CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX -> "TRANSFORM_MATRIX"
          CameraMetadata.COLOR_CORRECTION_MODE_FAST -> "FAST"
          CameraMetadata.COLOR_CORRECTION_MODE_HIGH_QUALITY -> "HIGH_QUALITY"
          CameraMetadata.COLOR_CORRECTION_MODE_CCT -> "CCT"
          else -> "CC_$mode"
        }

    internal fun dynamicRangeProfileName(profile: Long): String =
        when (profile) {
          DynamicRangeProfiles.STANDARD -> "STANDARD"
          DynamicRangeProfiles.HLG10 -> "HLG10"
          DynamicRangeProfiles.HDR10 -> "HDR10"
          DynamicRangeProfiles.HDR10_PLUS -> "HDR10_PLUS"
          DynamicRangeProfiles.DOLBY_VISION_10B_HDR_REF -> "DOLBY_VISION_10B_HDR_REF"
          DynamicRangeProfiles.DOLBY_VISION_10B_HDR_REF_PO -> "DOLBY_VISION_10B_HDR_REF_PO"
          DynamicRangeProfiles.DOLBY_VISION_10B_HDR_OEM -> "DOLBY_VISION_10B_HDR_OEM"
          DynamicRangeProfiles.DOLBY_VISION_10B_HDR_OEM_PO -> "DOLBY_VISION_10B_HDR_OEM_PO"
          DynamicRangeProfiles.DOLBY_VISION_8B_HDR_REF -> "DOLBY_VISION_8B_HDR_REF"
          DynamicRangeProfiles.DOLBY_VISION_8B_HDR_OEM -> "DOLBY_VISION_8B_HDR_OEM"
          else -> "PROFILE_0x${profile.toString(16).uppercase()}"
        }
  }
}
