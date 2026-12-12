package com.shutterly.camera.capabilities

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.params.StreamConfigurationMap
import android.os.Build
import android.util.Range
import android.util.Rational
import android.util.Size
import android.util.SizeF
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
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
                  sortedSizes
                      .take(CameraCapabilityInspector.MAX_SAMPLE_RESOLUTIONS)
                      .map { it.toSizeInfo() },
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

/** Result of probing CameraX provider and vendor ExtensionsManager support per camera ID. */
data class CameraXExtensionProbeResult(
    val cameraXAvailable: Boolean,
    val extensionsAvailable: Boolean,
    val extensionsByCameraId: Map<String, List<CameraExtensionStatus>>,
    val errorMessage: String? = null,
)

interface CameraXExtensionProber {
  suspend fun probe(): CameraXExtensionProbeResult
}

/** Probes CameraX [ProcessCameraProvider] and [ExtensionsManager] on the live device. */
class AndroidCameraXExtensionProber(
    private val context: Context,
    private val executor: Executor = Executors.newSingleThreadExecutor(),
) : CameraXExtensionProber {

  @OptIn(ExperimentalCamera2Interop::class)
  override suspend fun probe(): CameraXExtensionProbeResult {
    return try {
      val cameraProvider = ProcessCameraProvider.getInstance(context).await(executor)
      val extensionsManager =
          try {
            ExtensionsManager.getInstanceAsync(context, cameraProvider).await(executor)
          } catch (t: Throwable) {
            return CameraXExtensionProbeResult(
                cameraXAvailable = true,
                extensionsAvailable = false,
                extensionsByCameraId = emptyMap(),
                errorMessage = "ExtensionsManager unavailable: ${t.message ?: t.javaClass.simpleName}",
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

    val cameras =
        allIds.map { cameraId ->
          val reader = characteristicsCache[cameraId]
          val isListed = listedSet.contains(cameraId)
          val parents = parentLogicalMap[cameraId].orEmpty().distinct()
          val extensions = extensionProbe?.extensionsByCameraId?.get(cameraId).orEmpty()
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
            )
          }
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
        supportsTenBitDynamicRange =
            if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
              capabilitySet.contains(
                  CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT,
              )
            } else {
              false
            },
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
    )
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
  }
}
