package com.shutterly.camera.capabilities

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraCapabilityRegistryTest {

  @Test
  fun `caches S25-like capability snapshot and derives rear and front presets`() = runTest {
    val registry = CameraCapabilityRegistry()
    var inspectCalls = 0
    val snapshot = buildS25Snapshot()

    val first =
        registry.getOrInspect(forceRefresh = false) {
          inspectCalls += 1
          snapshot
        }
    val second =
        registry.getOrInspect(forceRefresh = false) {
          inspectCalls += 1
          snapshot
        }

    assertEquals(1, inspectCalls)
    assertEquals(first, second)
    assertTrue(registry.hasCachedCapabilities())

    assertEquals("0", registry.getPrimaryCameraId("BACK"))
    assertEquals("1", registry.getPrimaryCameraId("FRONT"))

    val rearPresets = registry.getPresets("BACK")
    assertEquals(listOf("0.6×", "1×", "3×"), rearPresets.map { it.label })
    assertEquals("0", rearPresets[0].targetCameraId)
    assertEquals(0.6f, rearPresets[0].zoomRatio, 0.001f)
    assertTrue(rearPresets[0].isFixedFocus)

    assertEquals("0", rearPresets[1].targetCameraId)
    assertEquals(1.0f, rearPresets[1].zoomRatio, 0.001f)
    assertTrue(rearPresets[1].isDefault)
    assertFalse(rearPresets[1].isFixedFocus)

    assertEquals("0", rearPresets[2].targetCameraId)
    assertEquals(3.0f, rearPresets[2].zoomRatio, 0.001f)
    assertFalse(rearPresets[2].isFixedFocus)

    val frontPresets = registry.getPresets("FRONT")
    assertEquals(1, frontPresets.size)
    assertEquals("1×", frontPresets[0].label)
    assertEquals("1", frontPresets[0].targetCameraId)
    assertFalse(frontPresets[0].isFixedFocus)
  }

  @Test
  fun `exposes flash, torch, EV range, focus capability, and zoom-aware fixed focus`() {
    val registry = CameraCapabilityRegistry()
    registry.update(buildS25Snapshot())

    val backLogical = registry.getLensProfile("0")
    assertNotNull(backLogical)
    assertTrue(backLogical!!.hasFlashUnit)
    assertTrue(backLogical.supportsTorch)
    assertTrue(backLogical.supportsAutoFocus)
    assertFalse(backLogical.isFixedFocus)
    assertTrue(backLogical.supportsExposureCompensation)
    assertEquals(IntRangeInfo(-20, 20), backLogical.exposureCompensationRange)
    assertEquals(0.1, backLogical.exposureCompensationStep, 0.001)

    // Logical 0 switches to fixed-focus ultrawide sub-camera 2 below 1.0x
    assertTrue(registry.isFixedFocusAtZoom("0", 0.6f))
    assertFalse(registry.isFixedFocusAtZoom("0", 1.0f))
    assertFalse(registry.isFixedFocusAtZoom("0", 3.0f))

    val ultrawide = registry.getLensProfile("2")!!
    assertTrue(ultrawide.isFixedFocus)
    assertFalse(ultrawide.supportsAutoFocus)

    val front = registry.getLensProfile("1")!!
    assertFalse(front.hasFlashUnit)
    assertFalse(front.supportsTorch)
    assertTrue(front.supportsAutoFocus)

    assertEquals(0.6f, registry.clampZoomRatio("0", 0.2f), 0.001f)
    assertEquals(10.0f, registry.clampZoomRatio("0", 25.0f), 0.001f)
    assertEquals(-20, registry.clampExposureCompensationIndex("0", -99))
    assertEquals(20, registry.clampExposureCompensationIndex("0", 99))
  }

  @Test
  fun `falls back to separate listed rear ultrawide when logical zoom starts at 1x`() {
    val registry = CameraCapabilityRegistry()
    val wide =
        sampleDevice(
            cameraId = "0",
            listed = true,
            facing = "BACK",
            focalMm = 5.4f,
            zoomRange = FloatRangeInfo(1.0f, 8.0f),
            minFocusDiopters = 10.0f,
            hasFlash = true,
        )
    val separateUltrawide =
        sampleDevice(
            cameraId = "2",
            listed = true,
            facing = "BACK",
            focalMm = 2.2f,
            zoomRange = FloatRangeInfo(1.0f, 4.0f),
            minFocusDiopters = 0.0f,
            hasFlash = false,
        )
    registry.update(
        CameraCapabilityMatrixSnapshot(
            generatedAtMs = 1L,
            deviceManufacturer = "samsung",
            deviceModel = "test",
            sdkInt = 35,
            logicalCameraIdCount = 2,
            totalEnumeratedCameraCount = 2,
            cameraXAvailable = true,
            cameraXExtensionsAvailable = false,
            cameraXError = null,
            cameras = listOf(wide, separateUltrawide),
        ),
    )

    val presets = registry.getPresets("BACK")
    assertEquals(listOf("0.6×", "1×", "3×"), presets.map { it.label })
    assertEquals("2", presets[0].targetCameraId)
    assertEquals(1.0f, presets[0].zoomRatio, 0.001f)
    assertTrue(presets[0].isFixedFocus)
  }

  private fun buildS25Snapshot(): CameraCapabilityMatrixSnapshot {
    val backLogical =
        sampleDevice(
            cameraId = "0",
            listed = true,
            facing = "BACK",
            isLogical = true,
            physicalIds = listOf("2", "5", "6"),
            focalMm = 5.4f,
            zoomRange = FloatRangeInfo(0.6f, 10.0f),
            minFocusDiopters = 10.0f,
            hasFlash = true,
            pixelSize = SizeInfo(4080, 3060, 12.48),
        )
    val frontMain =
        sampleDevice(
            cameraId = "1",
            listed = true,
            facing = "FRONT",
            focalMm = 3.3f,
            zoomRange = FloatRangeInfo(1.0f, 8.0f),
            minFocusDiopters = 5.0f,
            hasFlash = false,
            pixelSize = SizeInfo(4000, 3000, 12.0),
        )
    val ultrawide =
        sampleDevice(
            cameraId = "2",
            listed = true,
            facing = "BACK",
            parentIds = listOf("0"),
            focalMm = 2.2f,
            zoomRange = FloatRangeInfo(1.0f, 8.0f),
            minFocusDiopters = 0.0f,
            hasFlash = true,
            pixelSize = SizeInfo(4000, 3000, 12.0),
        )
    val frontCropped =
        sampleDevice(
            cameraId = "3",
            listed = true,
            facing = "FRONT",
            focalMm = 3.3f,
            zoomRange = FloatRangeInfo(1.0f, 8.0f),
            minFocusDiopters = 5.0f,
            hasFlash = false,
            pixelSize = SizeInfo(3392, 2544, 8.63),
        )
    val telePhysical =
        sampleDevice(
            cameraId = "6",
            listed = false,
            facing = "BACK",
            parentIds = listOf("0"),
            focalMm = 7.0f,
            zoomRange = FloatRangeInfo(1.0f, 8.0f),
            minFocusDiopters = 2.5f,
            hasFlash = true,
            pixelSize = SizeInfo(3648, 2736, 9.98),
        )

    return CameraCapabilityMatrixSnapshot(
        generatedAtMs = 100L,
        deviceManufacturer = "samsung",
        deviceModel = "SM-S931B",
        sdkInt = 36,
        logicalCameraIdCount = 4,
        totalEnumeratedCameraCount = 5,
        cameraXAvailable = true,
        cameraXExtensionsAvailable = true,
        cameraXError = null,
        cameras = listOf(backLogical, frontMain, ultrawide, frontCropped, telePhysical),
    )
  }

  private fun sampleDevice(
      cameraId: String,
      listed: Boolean,
      facing: String,
      isLogical: Boolean = false,
      physicalIds: List<String> = emptyList(),
      parentIds: List<String> = emptyList(),
      focalMm: Float,
      zoomRange: FloatRangeInfo,
      minFocusDiopters: Float,
      hasFlash: Boolean,
      pixelSize: SizeInfo = SizeInfo(4000, 3000, 12.0),
  ): CameraDeviceCapability =
      CameraDeviceCapability(
          cameraId = cameraId,
          listedInCameraIdList = listed,
          isPhysicalOnly = !listed && parentIds.isNotEmpty(),
          parentLogicalIds = parentIds,
          lensFacing = facing,
          hardwareLevel = "LEVEL_3",
          isLogicalMultiCamera = isLogical,
          physicalCameraIds = physicalIds,
          sensorOrientation = 90,
          focalLengthsMm = listOf(focalMm),
          aperturesFNumber = listOf(1.8f),
          sensorPhysicalSizeMm = null,
          pixelArraySize = pixelSize,
          activeArraySize = pixelSize,
          capabilities = listOf("BACKWARD_COMPATIBLE"),
          supportsRaw = true,
          supportsManualSensor = true,
          supportsManualPostProcessing = true,
          supportsReadSensorSettings = true,
          supportsBurstCapture = true,
          supportsTenBitDynamicRange = true,
          supportsUltraHighResolution = false,
          streamCapabilities = emptyList(),
          maxResolutionStreamCapabilities = emptyList(),
          manualSensor =
              ManualSensorCapabilities(
                  isoRange = IntRangeInfo(25, 3200),
                  exposureTimeRangeNs = LongRangeInfo(49_854L, 149_993_768L),
                  maxAnalogSensitivity = 403,
                  focusDistanceCalibration = "APPROXIMATE",
                  minimumFocusDistanceDiopters = minFocusDiopters,
                  hyperfocalDistanceDiopters = 0.25f,
                  exposureCompensationRange = IntRangeInfo(-20, 20),
                  exposureCompensationStep = 0.1,
                  zoomRatioRange = zoomRange,
                  aeModes = listOf("ON"),
                  afModes =
                      if (minFocusDiopters > 0f) listOf("CONTINUOUS_PICTURE") else listOf("OFF"),
                  awbModes = listOf("AUTO"),
                  opticalStabilizationModes = listOf("OFF"),
                  videoStabilizationModes = listOf("OFF"),
              ),
          cameraXExtensions = listOf(CameraExtensionStatus("NIGHT", 4, true)),
          hasFlashUnit = hasFlash,
      )
}
