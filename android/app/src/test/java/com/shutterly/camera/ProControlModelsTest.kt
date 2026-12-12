package com.shutterly.camera

import android.hardware.camera2.CameraMetadata
import com.shutterly.camera.capabilities.FloatRangeInfo
import com.shutterly.camera.capabilities.IntRangeInfo
import com.shutterly.camera.capabilities.LensCapabilityProfile
import com.shutterly.camera.capabilities.LongRangeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProControlModelsTest {

  private fun s25WideProfile(
      colorCorrectionModes: List<String> = listOf("FAST", "HIGH_QUALITY", "TRANSFORM_MATRIX", "CCT"),
  ): LensCapabilityProfile =
      LensCapabilityProfile(
          cameraId = "0",
          lensFacing = "BACK",
          listedInCameraIdList = true,
          isPhysicalOnly = false,
          isLogicalMultiCamera = true,
          physicalCameraIds = listOf("2", "5", "6"),
          focalLengthsMm = listOf(5.4f),
          aperturesFNumber = listOf(1.8f),
          zoomRatioRange = FloatRangeInfo(0.6f, 10.0f),
          hasFlashUnit = true,
          supportsTorch = true,
          exposureCompensationRange = IntRangeInfo(-20, 20),
          exposureCompensationStep = 0.1,
          supportsExposureCompensation = true,
          minimumFocusDistanceDiopters = 10.0f,
          isFixedFocus = false,
          supportsAutoFocus = true,
          supportsRaw = true,
          supportsTenBitDynamicRange = true,
          supportedExtensions = listOf("BOKEH", "NIGHT"),
          isoRange = IntRangeInfo(25, 3200),
          exposureTimeRangeNs = LongRangeInfo(49_854L, 149_993_768L),
          hyperfocalDistanceDiopters = 0.247f,
          awbModes = listOf("OFF", "AUTO", "INCANDESCENT", "DAYLIGHT", "CLOUDY_DAYLIGHT"),
          colorCorrectionModes = colorCorrectionModes,
          colorTemperatureRange = IntRangeInfo(2000, 10000),
          supportsManualSensor = true,
          supportsManualWhiteBalance = true,
          supportsColorTemperature = true,
          aeLockAvailable = true,
          awbLockAvailable = true,
          supportsOpticalStabilization = true,
      )

  private fun s25UltrawideProfile(): LensCapabilityProfile =
      LensCapabilityProfile(
          cameraId = "2",
          lensFacing = "BACK",
          listedInCameraIdList = true,
          isPhysicalOnly = false,
          isLogicalMultiCamera = false,
          physicalCameraIds = emptyList(),
          focalLengthsMm = listOf(2.2f),
          aperturesFNumber = listOf(2.2f),
          zoomRatioRange = FloatRangeInfo(1.0f, 8.0f),
          hasFlashUnit = true,
          supportsTorch = true,
          exposureCompensationRange = IntRangeInfo(-20, 20),
          exposureCompensationStep = 0.1,
          supportsExposureCompensation = true,
          minimumFocusDistanceDiopters = 0.0f,
          isFixedFocus = true,
          supportsAutoFocus = false,
          supportsRaw = true,
          supportsTenBitDynamicRange = true,
          supportedExtensions = listOf("NIGHT"),
          isoRange = IntRangeInfo(48, 3200),
          exposureTimeRangeNs = LongRangeInfo(49_854L, 149_993_768L),
          hyperfocalDistanceDiopters = 1.273f,
          awbModes = listOf("OFF", "AUTO", "DAYLIGHT"),
          colorCorrectionModes = listOf("FAST", "TRANSFORM_MATRIX"),
          colorTemperatureRange = IntRangeInfo(2000, 10000),
          supportsManualSensor = true,
          supportsManualWhiteBalance = true,
          supportsColorTemperature = false,
          aeLockAvailable = true,
          awbLockAvailable = true,
          supportsOpticalStabilization = false,
      )

  @Test
  fun `clamps manual ISO, shutter speed, focus distance, and Kelvin within hardware bounds`() {
    val profile = s25WideProfile()
    val state =
        ProControlResolver.resolve(
            current = ProControlState(),
            patch =
                ProControlsPatch(
                    manualIso = 12800,
                    manualShutterSpeedNs = 5_000_000_000L,
                    manualFocusDistanceDiopters = 25.0f,
                    colorTemperatureKelvin = 1200,
                ),
            profile = profile,
            isFixedFocusAtActiveZoom = false,
            liveTelemetry = null,
            activePhysicalCameraId = "5",
        )

    assertEquals(ProControlMode.MANUAL, state.isoMode)
    assertEquals(3200, state.manualIso)
    assertEquals(ProControlMode.MANUAL, state.shutterMode)
    assertEquals(149_993_768L, state.manualShutterSpeedNs)
    assertEquals(ProControlMode.MANUAL, state.focusMode)
    assertEquals(10.0f, state.manualFocusDistanceDiopters!!, 0.001f)
    assertEquals(CameraWhiteBalanceMode.MANUAL, state.wbMode)
    assertEquals(2000, state.colorTemperatureKelvin)
    assertNotNull(state.rggbGains)
    assertEquals("5", state.activePhysicalCameraId)
  }

  @Test
  fun `fixed-focus lens guards manual focus and AF-L while preserving AE controls`() {
    val ultrawide = s25UltrawideProfile()
    val state =
        ProControlResolver.resolve(
            current = ProControlState(),
            patch =
                ProControlsPatch(
                    manualIso = 10,
                    manualFocusDistanceDiopters = 4.0f,
                    afLocked = true,
                    aeLocked = true,
                ),
            profile = ultrawide,
            isFixedFocusAtActiveZoom = true,
            liveTelemetry = null,
            activePhysicalCameraId = "2",
        )

    assertEquals(ProControlMode.MANUAL, state.isoMode)
    assertEquals(48, state.manualIso) // clamped to ultrawide min 48
    assertEquals(ProControlMode.AUTO, state.focusMode)
    assertNull(state.manualFocusDistanceDiopters)
    assertFalse(state.afLocked)
    assertTrue(state.isFixedFocus)
    assertFalse(state.isManualFocusSupported)
    assertFalse(state.isAfLockSupported)
    assertTrue(state.aeLocked)
  }

  @Test
  fun `unsupported manual sensor and manual WB degrade gracefully to AUTO`() {
    val limitedProfile =
        s25WideProfile().copy(
            supportsManualSensor = false,
            isoRange = null,
            exposureTimeRangeNs = null,
            supportsManualWhiteBalance = false,
            awbModes = listOf("AUTO", "DAYLIGHT"),
            aeLockAvailable = false,
        )

    val state =
        ProControlResolver.resolve(
            current = ProControlState(),
            patch =
                ProControlsPatch(
                    manualIso = 800,
                    manualShutterSpeedNs = 10_000_000L,
                    wbMode = CameraWhiteBalanceMode.MANUAL,
                    aeLocked = true,
                ),
            profile = limitedProfile,
            isFixedFocusAtActiveZoom = false,
            liveTelemetry = null,
        )

    assertEquals(ProControlMode.AUTO, state.isoMode)
    assertNull(state.manualIso)
    assertEquals(ProControlMode.AUTO, state.shutterMode)
    assertNull(state.manualShutterSpeedNs)
    assertEquals(CameraWhiteBalanceMode.AUTO, state.wbMode)
    assertFalse(state.aeLocked)
  }

  @Test
  fun `toCamera2Request handles semi-auto ISO priority, independent AF-L and AE-L, and CCT vs matrix`() {
    val profileWithCct = s25WideProfile()
    val live =
        LiveCaptureTelemetry(
            iso = 160,
            shutterSpeedNs = 12_000_000L,
            focusDistanceDiopters = 1.5f,
            colorTemperature = 5400,
        )

    // Semi-auto ISO priority (manual ISO, auto shutter seeded from live telemetry) + AF-L
    val isoPriorityState =
        ProControlResolver.resolve(
            current = ProControlState(),
            patch =
                ProControlsPatch(
                    manualIso = 400,
                    afLocked = true,
                    colorTemperatureKelvin = 6200,
                ),
            profile = profileWithCct,
            isFixedFocusAtActiveZoom = false,
            liveTelemetry = live,
        )
    val cctReq =
        ProControlResolver.toCamera2Request(
            state = isoPriorityState,
            profile = profileWithCct,
            liveTelemetry = live,
            lockedFocusDistanceFallback = 1.5f,
        )
    assertTrue(cctReq.aeModeOff)
    assertEquals(400, cctReq.sensorSensitivity)
    assertEquals(12_000_000L, cctReq.sensorExposureTimeNs)
    assertNull(cctReq.aeLock) // aeModeOff owns exposure
    assertTrue(cctReq.afModeOff)
    assertEquals(1.5f, cctReq.lensFocusDistance!!, 0.001f)
    assertEquals(CameraMetadata.CONTROL_AWB_MODE_OFF, cctReq.awbMode)
    assertTrue(cctReq.useColorTemperatureCct)
    assertFalse(cctReq.useTransformMatrix)
    assertEquals(6200, cctReq.colorTemperatureKelvin)

    // Auto exposure with independent AE-L and matrix fallback on pre-SDK-36 device
    val profileNoCct = s25WideProfile(colorCorrectionModes = listOf("FAST", "TRANSFORM_MATRIX"))
    val aeLockedState =
        ProControlResolver.resolve(
            current = ProControlState(),
            patch =
                ProControlsPatch(
                    aeLocked = true,
                    wbMode = CameraWhiteBalanceMode.MANUAL,
                    colorTemperatureKelvin = 3200,
                ),
            profile = profileNoCct,
            isFixedFocusAtActiveZoom = false,
            liveTelemetry = live,
        )
    val matrixReq =
        ProControlResolver.toCamera2Request(
            state = aeLockedState,
            profile = profileNoCct,
            liveTelemetry = live,
        )
    assertFalse(matrixReq.aeModeOff)
    assertEquals(true, matrixReq.aeLock)
    assertFalse(matrixReq.afModeOff)
    assertFalse(matrixReq.useColorTemperatureCct)
    assertTrue(matrixReq.useTransformMatrix)
    assertNotNull(matrixReq.rggbGains)
  }

  @Test
  fun `ColorTemperatureConverter produces monotonic WB gains and round-trips Kelvin`() {
    val warm = ColorTemperatureConverter.kelvinToRggbGains(2800)
    val neutral = ColorTemperatureConverter.kelvinToRggbGains(5500)
    val cool = ColorTemperatureConverter.kelvinToRggbGains(8500)

    // Warm light requires lower R gain / higher B gain than cool light
    assertTrue(warm.red < cool.red)
    assertTrue(warm.blue > cool.blue)
    assertTrue(neutral.red > warm.red && neutral.red < cool.red)

    val roundTripWarm = ColorTemperatureConverter.rggbGainsToKelvin(warm)
    val roundTripCool = ColorTemperatureConverter.rggbGainsToKelvin(cool)
    assertTrue(kotlin.math.abs(roundTripWarm - 2800) <= 150)
    assertTrue(kotlin.math.abs(roundTripCool - 8500) <= 150)
  }
}
