package com.shutterly.camera.capabilities

import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraCapabilityInspectorTest {

  @Test
  fun `inspect enumerates logical and physical-only cameras with capabilities and extensions`() =
      runTest {
        val logicalBackReader =
            FakeCharacteristicsReader(
                lensFacing = CameraCharacteristics.LENS_FACING_BACK,
                hardwareLevel = CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3,
                physicalIds = listOf("2", "5"),
                capabilities =
                    intArrayOf(
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE,
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA,
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR,
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW,
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT,
                    ),
                focalLengths = listOf(5.4f),
                apertures = listOf(1.8f),
                isoRange = IntRangeInfo(50, 3200),
                exposureRangeNs = LongRangeInfo(100_000L, 30_000_000_000L),
                zoomRange = FloatRangeInfo(0.6f, 30.0f),
                hasFlash = true,
                oisModes = listOf("OFF"),
                streams =
                    listOf(
                        FormatStreamCapabilities(
                            formatCode = ImageFormat.JPEG,
                            formatName = "JPEG",
                            outputCount = 2,
                            maxResolution = SizeInfo(4000, 3000, 12.0),
                            minResolution = SizeInfo(1920, 1080, 2.07),
                            highResolutionCount = 0,
                            maxHighResolution = null,
                            sampleResolutions =
                                listOf(SizeInfo(4000, 3000, 12.0), SizeInfo(1920, 1080, 2.07)),
                        ),
                        FormatStreamCapabilities(
                            formatCode = ImageFormat.RAW_SENSOR,
                            formatName = "RAW_SENSOR",
                            outputCount = 1,
                            maxResolution = SizeInfo(4000, 3000, 12.0),
                            minResolution = SizeInfo(4000, 3000, 12.0),
                            highResolutionCount = 0,
                            maxHighResolution = null,
                            sampleResolutions = listOf(SizeInfo(4000, 3000, 12.0)),
                        ),
                    ),
            )

        val physicalTeleReader =
            FakeCharacteristicsReader(
                lensFacing = CameraCharacteristics.LENS_FACING_BACK,
                hardwareLevel = CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL,
                physicalIds = emptyList(),
                capabilities =
                    intArrayOf(
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE,
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR,
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW,
                    ),
                focalLengths = listOf(19.0f),
                apertures = listOf(2.4f),
                isoRange = IntRangeInfo(50, 1600),
                exposureRangeNs = LongRangeInfo(200_000L, 10_000_000_000L),
                zoomRange = null,
                oisModes = listOf("OFF", "ON"),
                streams =
                    listOf(
                        FormatStreamCapabilities(
                            formatCode = ImageFormat.JPEG,
                            formatName = "JPEG",
                            outputCount = 1,
                            maxResolution = SizeInfo(4000, 3000, 12.0),
                            minResolution = SizeInfo(4000, 3000, 12.0),
                            highResolutionCount = 0,
                            maxHighResolution = null,
                            sampleResolutions = listOf(SizeInfo(4000, 3000, 12.0)),
                        ),
                    ),
            )

        val ultrawideReader =
            FakeCharacteristicsReader(
                lensFacing = CameraCharacteristics.LENS_FACING_BACK,
                hardwareLevel = CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED,
                physicalIds = emptyList(),
                capabilities =
                    intArrayOf(
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE,
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR,
                        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW,
                    ),
                focalLengths = listOf(2.2f),
                apertures = listOf(2.2f),
                isoRange = IntRangeInfo(48, 3200),
                exposureRangeNs = LongRangeInfo(49_854L, 149_993_768L),
                zoomRange = FloatRangeInfo(1.0f, 8.0f),
                oisModes = listOf("OFF"),
                streams = emptyList(),
            )

        val frontReader =
            FakeCharacteristicsReader(
                lensFacing = CameraCharacteristics.LENS_FACING_FRONT,
                hardwareLevel = CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL,
                physicalIds = emptyList(),
                capabilities =
                    intArrayOf(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE),
                focalLengths = listOf(2.2f),
                apertures = listOf(2.2f),
                isoRange = null,
                exposureRangeNs = null,
                zoomRange = null,
                streams = emptyList(),
            )

        val source =
            object : CameraCharacteristicsSource {
              override fun getCameraIdList(): List<String> = listOf("0", "1", "2")

              override fun getCameraCharacteristics(cameraId: String): CameraCharacteristicsReader =
                  when (cameraId) {
                    "0" -> logicalBackReader
                    "1" -> frontReader
                    "2" -> ultrawideReader
                    "5" -> physicalTeleReader
                    else -> error("Unknown camera $cameraId")
                  }
            }

        val extensionProber =
            object : CameraXExtensionProber {
              override suspend fun probe(): CameraXExtensionProbeResult =
                  CameraXExtensionProbeResult(
                      cameraXAvailable = true,
                      extensionsAvailable = true,
                      extensionsByCameraId =
                          mapOf("0" to listOf(CameraExtensionStatus("NIGHT", 4, true))),
                  )
            }

        val inspector =
            CameraCapabilityInspector(
                characteristicsSource = source,
                extensionProber = extensionProber,
                videoCodecProber =
                    object : VideoCodecProber {
                      override fun probe(): VideoCodecProbeResult =
                          VideoCodecProbeResult(
                              supportedCodecs = listOf("H264", "HEVC"),
                              supportsTenBitHevc = true,
                          )
                    },
                nowMs = { 999L },
                sdkIntProvider = { 36 },
                manufacturerProvider = { "samsung" },
                modelProvider = { "SM-S931B" },
            )

        val snapshot = inspector.inspect()

        assertEquals(999L, snapshot.generatedAtMs)
        assertEquals(3, snapshot.logicalCameraIdCount)
        assertEquals(4, snapshot.totalEnumeratedCameraCount)
        assertTrue(snapshot.cameraXAvailable)
        assertTrue(snapshot.cameraXExtensionsAvailable)

        val logical = snapshot.cameras.first { it.cameraId == "0" }
        assertTrue(logical.listedInCameraIdList)
        assertFalse(logical.isPhysicalOnly)
        assertEquals("LEVEL_3", logical.hardwareLevel)
        assertTrue(logical.isLogicalMultiCamera)
        assertEquals(listOf("2", "5"), logical.physicalCameraIds)
        assertTrue(logical.supportsRaw)
        assertTrue(logical.supportsManualSensor)
        assertTrue(logical.hasFlashUnit)
        assertEquals(IntRangeInfo(50, 3200), logical.manualSensor.isoRange)
        assertEquals(FloatRangeInfo(0.6f, 30.0f), logical.manualSensor.zoomRatioRange)
        assertEquals(1, logical.cameraXExtensions.size)
        assertTrue(logical.cameraXExtensions.first().supported)

        val jpegStream = logical.streamCapabilities.first { it.formatName == "JPEG" }
        assertEquals(2, jpegStream.outputCount)
        assertEquals(2, jpegStream.resolutions.size)
        assertEquals(4000, jpegStream.maxResolution?.width)
        assertEquals(12.0, jpegStream.maxResolution?.megapixels ?: 0.0, 0.01)
        assertTrue(logical.supportedStillFormats.containsAll(listOf("JPEG", "RAW_SENSOR")))
        assertTrue(logical.supportsOpticalStabilization)
        assertEquals(listOf("5"), logical.oisSupportedPhysicalCameraIds)
        val videoCaps = logical.videoCapabilities
        assertNotNull(videoCaps)
        assertTrue(videoCaps!!.supportsOpticalStabilization)
        assertTrue(videoCaps.supportedFrameRates.contains(60))
        assertTrue(videoCaps.supportedDynamicRangeProfiles.contains("HLG10"))
        assertTrue(videoCaps.supportsTenBitHdr)
        assertEquals("HLG10", videoCaps.recommendedTenBitProfile)
        assertTrue(logical.manualSensor.aeLockAvailable)
        assertTrue(logical.manualSensor.awbLockAvailable)
        assertTrue(logical.manualSensor.supportsManualWhiteBalance)
        assertEquals(IntRangeInfo(2000, 10000), logical.manualSensor.colorTemperatureRange)

        val physicalOnly = snapshot.cameras.first { it.cameraId == "5" }
        assertFalse(physicalOnly.listedInCameraIdList)
        assertTrue(physicalOnly.isPhysicalOnly)
        assertEquals(listOf("0"), physicalOnly.parentLogicalIds)
        assertEquals(listOf(19.0f), physicalOnly.focalLengthsMm)
      }

  @Test
  fun `inspect records inspectionError when physical camera lookup fails`() = runTest {
    val logicalReader =
        FakeCharacteristicsReader(
            lensFacing = CameraCharacteristics.LENS_FACING_BACK,
            hardwareLevel = CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL,
            physicalIds = listOf("9"),
            capabilities =
                intArrayOf(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE),
            focalLengths = listOf(5.4f),
            apertures = listOf(1.8f),
            isoRange = null,
            exposureRangeNs = null,
            zoomRange = null,
            streams = emptyList(),
        )

    val source =
        object : CameraCharacteristicsSource {
          override fun getCameraIdList(): List<String> = listOf("0")

          override fun getCameraCharacteristics(cameraId: String): CameraCharacteristicsReader =
              if (cameraId == "0") logicalReader else throw IllegalArgumentException("Restricted")
        }

    val snapshot =
        CameraCapabilityInspector(
                characteristicsSource = source,
                sdkIntProvider = { 35 },
            )
            .inspect()

    assertEquals(2, snapshot.totalEnumeratedCameraCount)
    val brokenPhysical = snapshot.cameras.first { it.cameraId == "9" }
    assertTrue(brokenPhysical.isPhysicalOnly)
    assertNotNull(brokenPhysical.inspectionError)
    assertEquals("Restricted", brokenPhysical.inspectionError)
  }

  @Test
  fun `inspect gates HEIC format using Camera2 stream and HeifCodecProber`() = runTest {
    val reader =
        FakeCharacteristicsReader(
            lensFacing = CameraCharacteristics.LENS_FACING_BACK,
            hardwareLevel = CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3,
            physicalIds = emptyList(),
            capabilities =
                intArrayOf(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE),
            focalLengths = listOf(5.4f),
            apertures = listOf(1.8f),
            isoRange = null,
            exposureRangeNs = null,
            zoomRange = null,
            streams =
                listOf(
                    FormatStreamCapabilities(
                        formatCode = ImageFormat.JPEG,
                        formatName = "JPEG",
                        outputCount = 1,
                        maxResolution = SizeInfo(4080, 3060, 12.48),
                        minResolution = SizeInfo(4080, 3060, 12.48),
                        highResolutionCount = 0,
                        maxHighResolution = null,
                        sampleResolutions = listOf(SizeInfo(4080, 3060, 12.48)),
                    ),
                ),
        )
    val source =
        object : CameraCharacteristicsSource {
          override fun getCameraIdList(): List<String> = listOf("0")

          override fun getCameraCharacteristics(cameraId: String): CameraCharacteristicsReader =
              reader
        }

    val unsupportedSnapshot =
        CameraCapabilityInspector(
                characteristicsSource = source,
                heifCodecProber =
                    object : HeifCodecProber {
                      override fun probe(sdkInt: Int): HeifCapabilityProbeResult =
                          HeifCapabilityProbeResult(supportsHeifEncoding = false)
                    },
                sdkIntProvider = { 36 },
            )
            .inspect()
    val unsupportedCam = unsupportedSnapshot.cameras.single()
    assertFalse(unsupportedCam.supportsHeif)
    assertFalse(unsupportedCam.supportedStillFormats.contains("HEIC"))

    val supportedSnapshot =
        CameraCapabilityInspector(
                characteristicsSource = source,
                heifCodecProber =
                    object : HeifCodecProber {
                      override fun probe(sdkInt: Int): HeifCapabilityProbeResult =
                          HeifCapabilityProbeResult(
                              supportsHeifEncoding = true,
                              encoderName = "c2.qti.heic.encoder",
                          )
                    },
                sdkIntProvider = { 36 },
            )
            .inspect()
    val supportedCam = supportedSnapshot.cameras.single()
    assertTrue(supportedCam.supportsHeif)
    assertTrue(supportedCam.supportedStillFormats.contains("HEIC"))
  }

  private class FakeCharacteristicsReader(
      private val lensFacing: Int,
      private val hardwareLevel: Int,
      private val physicalIds: List<String>,
      private val capabilities: IntArray,
      private val focalLengths: List<Float>,
      private val apertures: List<Float>,
      private val isoRange: IntRangeInfo?,
      private val exposureRangeNs: LongRangeInfo?,
      private val zoomRange: FloatRangeInfo?,
      private val streams: List<FormatStreamCapabilities>,
      private val hasFlash: Boolean = false,
      private val oisModes: List<String> = listOf("ON"),
  ) : CameraCharacteristicsReader {
    override fun hasFlashUnit(): Boolean = hasFlash
    override fun aeLockAvailable(): Boolean = true
    override fun awbLockAvailable(): Boolean = true
    override fun colorCorrectionModes(sdkInt: Int): List<String> =
        listOf("FAST", "HIGH_QUALITY", "TRANSFORM_MATRIX", "CCT")
    override fun colorTemperatureRange(sdkInt: Int): IntRangeInfo = IntRangeInfo(2000, 10000)
    override fun aeTargetFpsRanges(): List<IntRangeInfo> =
        listOf(IntRangeInfo(15, 30), IntRangeInfo(30, 30), IntRangeInfo(60, 60))
    override fun videoOutputResolutions(): List<SizeInfo> =
        listOf(SizeInfo(3840, 2160, 8.29), SizeInfo(1920, 1080, 2.07))
    override fun dynamicRangeProfiles(sdkInt: Int): List<String> = listOf("STANDARD", "HLG10")
    override fun recommendedTenBitDynamicRangeProfile(sdkInt: Int): String = "HLG10"
    override fun lensFacing(): Int = lensFacing

    override fun hardwareLevel(): Int = hardwareLevel

    override fun physicalCameraIds(sdkInt: Int): List<String> = physicalIds

    override fun availableCapabilities(): IntArray = capabilities

    override fun sensorOrientation(): Int = 90

    override fun availableFocalLengths(): List<Float> = focalLengths

    override fun availableApertures(): List<Float> = apertures

    override fun sensorPhysicalSizeMm(): List<Float> = listOf(7.6f, 5.7f)

    override fun pixelArraySize(): SizeInfo = SizeInfo(4000, 3000, 12.0)

    override fun activeArraySize(): SizeInfo = SizeInfo(4000, 3000, 12.0)

    override fun defaultStreamCapabilities(): List<FormatStreamCapabilities> = streams

    override fun maxResolutionStreamCapabilities(sdkInt: Int): List<FormatStreamCapabilities> =
        emptyList()

    override fun manualSensorCapabilities(sdkInt: Int): ManualSensorCapabilities =
        ManualSensorCapabilities(
            isoRange = isoRange,
            exposureTimeRangeNs = exposureRangeNs,
            maxAnalogSensitivity = 1600,
            focusDistanceCalibration = "APPROXIMATE",
            minimumFocusDistanceDiopters = 10.0f,
            hyperfocalDistanceDiopters = 0.2f,
            exposureCompensationRange = IntRangeInfo(-20, 20),
            exposureCompensationStep = 0.1,
            zoomRatioRange = zoomRange,
            aeModes = listOf("ON"),
            afModes = listOf("CONTINUOUS_PICTURE"),
            awbModes = listOf("OFF", "AUTO", "DAYLIGHT"),
            opticalStabilizationModes = oisModes,
            videoStabilizationModes = listOf("ON"),
            colorCorrectionModes = colorCorrectionModes(sdkInt),
            colorTemperatureRange = colorTemperatureRange(sdkInt),
            aeLockAvailable = aeLockAvailable(),
            awbLockAvailable = awbLockAvailable(),
            aeTargetFpsRanges = aeTargetFpsRanges(),
            supportsManualWhiteBalance = true,
            supportsColorTemperature = true,
        )
  }
}
