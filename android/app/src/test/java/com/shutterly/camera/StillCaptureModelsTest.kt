package com.shutterly.camera

import android.graphics.ImageFormat
import com.shutterly.camera.capabilities.CameraDeviceCapability
import com.shutterly.camera.capabilities.FormatStreamCapabilities
import com.shutterly.camera.capabilities.ManualSensorCapabilities
import com.shutterly.camera.capabilities.SizeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StillCaptureModelsTest {

  @Test
  fun `StillResolutionSelector filters 4_3, 16_9, and derives 1_1 options from hardware JPEG stream`() {
    val device = createDeviceWithJpegSizes(
        SizeInfo(4080, 3060, 12.48),
        SizeInfo(3840, 2160, 8.29),
        SizeInfo(3264, 2448, 7.99),
        SizeInfo(1920, 1440, 2.76),
        SizeInfo(1920, 1080, 2.07),
        SizeInfo(1280, 720, 0.92),
    )

    val fourThree = StillResolutionSelector.getSupportedResolutions(device, "4:3")
    assertEquals(listOf(4080, 3264, 1920), fourThree.map { it.width })
    assertEquals(listOf(3060, 2448, 1440), fourThree.map { it.height })

    val sixteenNine = StillResolutionSelector.getSupportedResolutions(device, "16:9")
    assertEquals(listOf(3840, 1920, 1280), sixteenNine.map { it.width })

    val square = StillResolutionSelector.getSupportedResolutions(device, "1:1")
    assertEquals(listOf(3060, 2448, 1440), square.map { it.width })
    assertEquals(listOf(3060, 2448, 1440), square.map { it.height })
    // 1:1 3060x3060 resolves back to 4080x3060 hardware JPEG capture size
    assertEquals(4080, square.first().captureWidth)
    assertEquals(3060, square.first().captureHeight)

    val resolvedSquare =
        StillResolutionSelector.resolveHardwareCaptureSize(
            device,
            "1:1",
            SizeInfo(3060, 3060, 9.36),
        )
    assertNotNull(resolvedSquare)
    assertEquals(4080, resolvedSquare?.captureWidth)
    assertEquals(3060, resolvedSquare?.captureHeight)
  }

  @Test
  fun `StillCaptureConfig requiresFullResStillBinding unbinds VideoCapture for Pro, RAW, HEIF, or custom size`() {
    assertFalse(StillCaptureConfig().requiresFullResStillBinding)
    assertTrue(StillCaptureConfig(proPhotoMode = true).requiresFullResStillBinding)
    assertTrue(StillCaptureConfig(fullResolution = true).requiresFullResStillBinding)
    assertTrue(StillCaptureConfig(format = StillCaptureFormat.RAW).requiresFullResStillBinding)
    assertTrue(StillCaptureConfig(format = StillCaptureFormat.JPEG_RAW).requiresFullResStillBinding)
    assertTrue(StillCaptureConfig(format = StillCaptureFormat.HEIF).requiresFullResStillBinding)
    assertTrue(
        StillCaptureConfig(targetResolution = SizeInfo(4080, 3060, 12.48))
            .requiresFullResStillBinding,
    )
  }

  @Test
  fun `bindWithStreamPolicy unbinds VideoCapture in STILL_FULL_RES and preserves M1 fallback otherwise`() {
    val fullRes =
        bindWithStreamPolicy(
            streamBindingMode = StreamBindingMode.STILL_FULL_RES,
            preferVideoOnFallback = true,
            bindBoth = { error("Should not bind VideoCapture in STILL_FULL_RES") },
            bindImageOnly = { "image-only" },
            bindVideoOnly = { error("Should not bind video-only in STILL_FULL_RES") },
        )
    assertEquals("image-only", fullRes.camera)
    assertTrue(fullRes.hasBoundImageCapture)
    assertFalse(fullRes.hasBoundVideoCapture)

    val hybrid =
        bindWithStreamPolicy(
            streamBindingMode = StreamBindingMode.PHOTO_AND_VIDEO,
            preferVideoOnFallback = false,
            bindBoth = { "both" },
            bindImageOnly = { "image-only" },
            bindVideoOnly = { "video-only" },
        )
    assertEquals("both", hybrid.camera)
    assertTrue(hybrid.hasBoundImageCapture)
    assertTrue(hybrid.hasBoundVideoCapture)
  }

  @Test
  fun `StillCaptureFormat fromString parses aliases cleanly`() {
    assertEquals(StillCaptureFormat.JPEG, StillCaptureFormat.fromString("jpg"))
    assertEquals(StillCaptureFormat.RAW, StillCaptureFormat.fromString("dng"))
    assertEquals(StillCaptureFormat.JPEG_RAW, StillCaptureFormat.fromString("JPEG+RAW"))
    assertEquals(StillCaptureFormat.HEIF, StillCaptureFormat.fromString("heic"))
  }

  private fun createDeviceWithJpegSizes(vararg sizes: SizeInfo): CameraDeviceCapability =
      CameraDeviceCapability(
          cameraId = "0",
          listedInCameraIdList = true,
          isPhysicalOnly = false,
          parentLogicalIds = emptyList(),
          lensFacing = "BACK",
          hardwareLevel = "LEVEL_3",
          isLogicalMultiCamera = true,
          physicalCameraIds = listOf("2", "5", "6"),
          sensorOrientation = 90,
          focalLengthsMm = listOf(5.4f),
          aperturesFNumber = listOf(1.8f),
          sensorPhysicalSizeMm = null,
          pixelArraySize = SizeInfo(4080, 3060, 12.48),
          activeArraySize = SizeInfo(4080, 3060, 12.48),
          capabilities = listOf("BACKWARD_COMPATIBLE", "RAW"),
          supportsRaw = true,
          supportsManualSensor = true,
          supportsManualPostProcessing = true,
          supportsReadSensorSettings = true,
          supportsBurstCapture = true,
          supportsTenBitDynamicRange = true,
          supportsUltraHighResolution = false,
          streamCapabilities =
              listOf(
                  FormatStreamCapabilities(
                      formatCode = ImageFormat.JPEG,
                      formatName = "JPEG",
                      outputCount = sizes.size,
                      maxResolution = sizes.firstOrNull(),
                      minResolution = sizes.lastOrNull(),
                      highResolutionCount = 0,
                      maxHighResolution = null,
                      sampleResolutions = sizes.take(4),
                      resolutions = sizes.toList(),
                  ),
              ),
          maxResolutionStreamCapabilities = emptyList(),
          manualSensor =
              ManualSensorCapabilities(
                  isoRange = null,
                  exposureTimeRangeNs = null,
                  maxAnalogSensitivity = null,
                  focusDistanceCalibration = "APPROXIMATE",
                  minimumFocusDistanceDiopters = 10f,
                  hyperfocalDistanceDiopters = 0.25f,
                  exposureCompensationRange = null,
                  exposureCompensationStep = null,
                  zoomRatioRange = null,
                  aeModes = listOf("ON"),
                  afModes = listOf("CONTINUOUS_PICTURE"),
                  awbModes = listOf("AUTO"),
                  opticalStabilizationModes = listOf("ON"),
                  videoStabilizationModes = listOf("ON"),
              ),
          cameraXExtensions = emptyList(),
          supportedStillFormats = listOf("JPEG", "RAW_SENSOR"),
      )
}
