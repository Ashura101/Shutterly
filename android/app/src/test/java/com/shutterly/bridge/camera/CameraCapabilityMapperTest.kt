package com.shutterly.bridge.camera

import com.facebook.react.bridge.WritableArray
import com.facebook.react.bridge.WritableMap
import com.shutterly.camera.AudioInputDeviceInfo
import com.shutterly.camera.AudioInputType
import com.shutterly.camera.AudioInputsSnapshot
import com.shutterly.camera.CameraExposureState
import com.shutterly.camera.CameraFlashMode
import com.shutterly.camera.CameraFlashState
import com.shutterly.camera.CameraFocusState
import com.shutterly.camera.CameraFocusStateResult
import com.shutterly.camera.CameraPreviewStatus
import com.shutterly.camera.CameraStateChangedEvent
import com.shutterly.camera.CameraVideoRecordingState
import com.shutterly.camera.CameraZoomState
import com.shutterly.camera.FocusPeakingColor
import com.shutterly.camera.FocusStateChangedEvent
import com.shutterly.camera.HistogramUpdatedEvent
import com.shutterly.camera.MonitoringStatus
import com.shutterly.camera.ProControlMode
import com.shutterly.camera.ProControlState
import com.shutterly.camera.ProTelemetryEvent
import com.shutterly.camera.ResolvedVideoConfig
import com.shutterly.camera.RggbGains
import com.shutterly.camera.SmokeCaptureResult
import com.shutterly.camera.VideoBitrateTier
import com.shutterly.camera.VideoCodec
import com.shutterly.camera.VideoHdrMode
import com.shutterly.camera.VideoRecordingEvent
import com.shutterly.camera.VideoRecordingResult
import com.shutterly.camera.VideoRecordingStatus
import com.shutterly.camera.VideoResolutionPreset
import com.shutterly.camera.VideoStabilizationMode
import com.shutterly.camera.ZoomChangedEvent
import com.shutterly.camera.CameraWhiteBalanceMode
import com.shutterly.media.ProPresetCameraSettings
import com.shutterly.media.ProPresetVideoSettings
import com.shutterly.media.ProShootingPreset
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import com.shutterly.camera.capabilities.CameraDeviceCapability
import com.shutterly.camera.capabilities.CameraExtensionStatus
import com.shutterly.camera.capabilities.IntRangeInfo
import com.shutterly.camera.capabilities.ManualSensorCapabilities
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertSame
import org.junit.Test

class CameraCapabilityMapperTest {

  @Test
  fun `toWritableMap maps capability snapshot, preview status, and smoke capture result`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = CameraCapabilityMapper(mapFactory = { map }, arrayFactory = { array })

    val snapshot =
        CameraCapabilityMatrixSnapshot(
            generatedAtMs = 1234L,
            deviceManufacturer = "samsung",
            deviceModel = "SM-S931B",
            sdkInt = 35,
            logicalCameraIdCount = 2,
            totalEnumeratedCameraCount = 4,
            cameraXAvailable = true,
            cameraXExtensionsAvailable = true,
            cameraXError = null,
            cameras =
                listOf(
                    CameraDeviceCapability(
                        cameraId = "0",
                        listedInCameraIdList = true,
                        isPhysicalOnly = false,
                        parentLogicalIds = emptyList(),
                        lensFacing = "BACK",
                        hardwareLevel = "LEVEL_3",
                        isLogicalMultiCamera = true,
                        physicalCameraIds = listOf("2", "5"),
                        sensorOrientation = 90,
                        focalLengthsMm = listOf(5.4f),
                        aperturesFNumber = listOf(1.8f),
                        sensorPhysicalSizeMm = null,
                        pixelArraySize = null,
                        activeArraySize = null,
                        capabilities = listOf("RAW"),
                        supportsRaw = true,
                        supportsManualSensor = true,
                        supportsManualPostProcessing = true,
                        supportsReadSensorSettings = true,
                        supportsBurstCapture = true,
                        supportsTenBitDynamicRange = true,
                        supportsUltraHighResolution = true,
                        streamCapabilities = emptyList(),
                        maxResolutionStreamCapabilities = emptyList(),
                        manualSensor =
                            ManualSensorCapabilities(
                                isoRange = IntRangeInfo(50, 3200),
                                exposureTimeRangeNs = null,
                                maxAnalogSensitivity = 1600,
                                focusDistanceCalibration = "APPROXIMATE",
                                minimumFocusDistanceDiopters = 10.0f,
                                hyperfocalDistanceDiopters = 0.2f,
                                exposureCompensationRange = IntRangeInfo(-20, 20),
                                exposureCompensationStep = 0.1,
                                zoomRatioRange = null,
                                aeModes = listOf("ON"),
                                afModes = listOf("CONTINUOUS_PICTURE"),
                                awbModes = listOf("AUTO"),
                                opticalStabilizationModes = listOf("ON"),
                                videoStabilizationModes = listOf("ON"),
                            ),
                        cameraXExtensions = listOf(CameraExtensionStatus("NIGHT", 4, true)),
                    ),
                ),
        )

    assertSame(map, mapper.toWritableMap(snapshot))
    verify {
      map.putDouble("generatedAtMs", 1234.0)
      map.putString("deviceModel", "SM-S931B")
      map.putInt("logicalCameraIdCount", 2)
      map.putInt("totalEnumeratedCameraCount", 4)
      map.putBoolean("cameraXAvailable", true)
      map.putString("cameraId", "0")
      map.putBoolean("supportsRaw", true)
    }

    val status =
        CameraPreviewStatus(
            isPreviewActive = true,
            activeCameraId = "0",
            lensFacing = "BACK",
            hasAttachedSurface = true,
            hasBoundImageCapture = true,
        )
    assertSame(map, mapper.toWritableMap(status))
    verify {
      map.putBoolean("isPreviewActive", true)
      map.putString("activeCameraId", "0")
      map.putString("lensFacing", "BACK")
    }

    val capture =
        SmokeCaptureResult(
            filePath = "/cache/smoke.jpg",
            fileSizeBytes = 2048L,
            width = 4000,
            height = 3000,
            captureDurationMs = 180L,
            cameraId = "0",
        )
    assertSame(map, mapper.toWritableMap(capture))
    verify {
      map.putString("filePath", "/cache/smoke.jpg")
      map.putDouble("fileSizeBytes", 2048.0)
      map.putInt("width", 4000)
      map.putInt("height", 3000)
      map.putDouble("captureDurationMs", 180.0)
    }
  }

  @Test
  fun `toWritableMap maps control results and throttled camera events`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = CameraCapabilityMapper(mapFactory = { map }, arrayFactory = { array })

    mapper.toWritableMap(
        CameraZoomState(
            cameraId = "0",
            zoomRatio = 3.0f,
            linearZoom = 0.255f,
            minZoomRatio = 0.6f,
            maxZoomRatio = 10.0f,
            isFixedFocus = false,
        ),
    )
    mapper.toWritableMap(
        CameraFocusStateResult(
            cameraId = "2",
            state = CameraFocusState.FIXED_FOCUS,
            normalizedX = 0.5f,
            normalizedY = 0.5f,
            isFixedFocus = true,
            isFocusSuccessful = false,
            aeMetered = true,
        ),
    )
    mapper.toWritableMap(
        CameraExposureState(
            cameraId = "0",
            exposureCompensationIndex = -5,
            minIndex = -20,
            maxIndex = 20,
            stepEv = 0.1,
            exposureCompensationEv = -0.5,
            isSupported = true,
        ),
    )
    mapper.toWritableMap(
        CameraFlashState(
            cameraId = "0",
            requestedMode = CameraFlashMode.TORCH,
            activeMode = CameraFlashMode.TORCH,
            hasFlashUnit = true,
            isTorchEnabled = true,
        ),
    )
    mapper.toWritableMap(
        CameraStateChangedEvent(
            sessionState = "PREVIEWING",
            isPreviewActive = true,
            activeCameraId = "0",
            lensFacing = "BACK",
            hasAttachedSurface = true,
            hasBoundImageCapture = true,
            timestampMs = 500L,
        ),
    )
    mapper.toWritableMap(
        FocusStateChangedEvent(
            cameraId = "0",
            state = "LOCKED",
            normalizedX = 0.4,
            normalizedY = 0.6,
            isFixedFocus = false,
            isFocusSuccessful = true,
            aeMetered = true,
            timestampMs = 600L,
        ),
    )
    mapper.toWritableMap(
        ZoomChangedEvent(
            cameraId = "0",
            zoomRatio = 2.0,
            linearZoom = 0.15,
            minZoomRatio = 0.6,
            maxZoomRatio = 10.0,
            isFixedFocus = false,
            timestampMs = 700L,
        ),
    )

    verify {
      map.putDouble("zoomRatio", 3.0)
      map.putString("state", "FIXED_FOCUS")
      map.putInt("exposureCompensationIndex", -5)
      map.putDouble("exposureCompensationEv", -0.5)
      map.putString("activeMode", "TORCH")
      map.putBoolean("isTorchEnabled", true)
      map.putString("sessionState", "PREVIEWING")
      map.putString("state", "LOCKED")
      map.putDouble("zoomRatio", 2.0)
    }
  }

  @Test
  fun `toWritableMap maps video recording status, result, and telemetry events`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = CameraCapabilityMapper(mapFactory = { map }, arrayFactory = { array })

    mapper.toWritableMap(
        CameraPreviewStatus(
            isPreviewActive = true,
            activeCameraId = "0",
            lensFacing = "BACK",
            hasAttachedSurface = true,
            hasBoundImageCapture = true,
            hasBoundVideoCapture = true,
        ),
    )
    mapper.toWritableMap(
        VideoRecordingStatus(
            state = CameraVideoRecordingState.PAUSED,
            cameraId = "0",
            lensFacing = "BACK",
            isRecording = true,
            isPaused = true,
            hasAudio = false,
            audioPermissionGranted = false,
            mutedFallback = true,
            elapsedDurationMs = 3400L,
            bytesWritten = 1_200_000L,
        ),
    )
    mapper.toWritableMap(
        VideoRecordingResult(
            mediaUri = "content://media/external/video/media/77",
            thumbnailUri = "file:///cache/thumbnails/SHT_VID_thumb.jpg",
            thumbnailWidth = 360,
            thumbnailHeight = 202,
            displayName = "SHT_VID.mp4",
            relativePath = "Movies/Shutterly",
            fileSizeBytes = 2_400_000L,
            width = 1920,
            height = 1080,
            durationMs = 4500L,
            hasAudio = false,
            audioPermissionGranted = false,
            mutedFallback = true,
            recordedAtMs = 1_765_539_679_000L,
            cameraId = "0",
            lensFacing = "BACK",
        ),
    )
    mapper.toWritableMap(
        VideoRecordingEvent(
            state = CameraVideoRecordingState.FINALIZED,
            cameraId = "0",
            lensFacing = "BACK",
            isRecording = false,
            isPaused = false,
            hasAudio = true,
            audioPermissionGranted = true,
            mutedFallback = false,
            elapsedDurationMs = 4500L,
            bytesWritten = 2_400_000L,
            outputUri = "content://media/external/video/media/77",
            thumbnailUri = "file:///cache/thumbnails/SHT_VID_thumb.jpg",
            timestampMs = 999L,
        ),
    )

    verify {
      map.putBoolean("hasBoundVideoCapture", true)
      map.putString("state", "PAUSED")
      map.putBoolean("mutedFallback", true)
      map.putString("mediaUri", "content://media/external/video/media/77")
      map.putString("relativePath", "Movies/Shutterly")
      map.putDouble("durationMs", 4500.0)
      map.putString("state", "FINALIZED")
      map.putString("outputUri", "content://media/external/video/media/77")
      map.putDouble("timestampMs", 999.0)
    }
  }

  @Test
  fun `toWritableMap maps ProControlState and ProTelemetryEvent`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = CameraCapabilityMapper(mapFactory = { map }, arrayFactory = { array })

    mapper.toWritableMap(
        ProControlState(
            cameraId = "0",
            isoMode = ProControlMode.MANUAL,
            manualIso = 400,
            shutterMode = ProControlMode.MANUAL,
            manualShutterSpeedNs = 10_000_000L,
            focusMode = ProControlMode.MANUAL,
            manualFocusDistanceDiopters = 2.5f,
            wbMode = CameraWhiteBalanceMode.MANUAL,
            colorTemperatureKelvin = 5500,
            rggbGains = RggbGains(1.2f, 1.0f, 1.0f, 1.8f),
            afLocked = false,
            aeLocked = true,
            isFixedFocus = false,
            isManualSensorSupported = true,
            isManualFocusSupported = true,
            isManualWhiteBalanceSupported = true,
            isAfLockSupported = true,
            isAeLockSupported = true,
            activePhysicalCameraId = "5",
        ),
    )

    mapper.toWritableMap(
        ProTelemetryEvent(
            cameraId = "0",
            activePhysicalCameraId = "6",
            activeFocalLengthMm = 7.0,
            activeApertureFNumber = 2.4,
            iso = 200,
            shutterSpeedNs = 8_000_000L,
            focusDistanceDiopters = 1.5,
            colorTemperature = 5400,
            afLocked = true,
            aeLocked = false,
            isoMode = "AUTO",
            shutterMode = "AUTO",
            focusMode = "AUTO",
            wbMode = "DAYLIGHT",
            isFixedFocus = false,
            afState = "FOCUSED_LOCKED",
            aeState = "CONVERGED",
            awbState = "CONVERGED",
            timestampMs = 1234L,
        ),
    )

    verify {
      map.putInt("manualIso", 400)
      map.putDouble("manualShutterSpeedNs", 10_000_000.0)
      map.putDouble("manualFocusDistanceDiopters", 2.5)
      map.putInt("colorTemperatureKelvin", 5500)
      map.putBoolean("aeLocked", true)
      map.putString("activePhysicalCameraId", "6")
      map.putDouble("activeFocalLengthMm", 7.0)
      map.putDouble("activeApertureFNumber", 2.4)
      map.putInt("iso", 200)
      map.putString("afState", "FOCUSED_LOCKED")
    }
  }

  @Test
  fun `toWritableMap maps MonitoringStatus and HistogramUpdatedEvent`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = CameraCapabilityMapper(mapFactory = { map }, arrayFactory = { array })

    mapper.toWritableMap(
        MonitoringStatus(
            histogramEnabled = true,
            rgbHistogramEnabled = true,
            focusPeakingEnabled = true,
            focusPeakingActive = false,
            focusPeakingColor = FocusPeakingColor.CYAN,
            focusPeakingSensitivity = 0.7f,
            zebraEnabled = true,
            zebraThreshold = 0.92f,
            isAnalyzerAttached = true,
            isFixedFocus = true,
        ),
    )

    val bins = List(64) { if (it == 10) 1.0 else 0.0 }
    mapper.toWritableMap(
        HistogramUpdatedEvent(
            cameraId = "0",
            bins = bins,
            redBins = bins,
            greenBins = bins,
            blueBins = bins,
            meanLuminance = 0.42,
            shadowClippingRatio = 0.05,
            highlightClippingRatio = 0.12,
            sampleCount = 76800,
            timestampMs = 888L,
        ),
    )

    verify {
      map.putBoolean("histogramEnabled", true)
      map.putBoolean("focusPeakingActive", false)
      map.putString("focusPeakingColor", "CYAN")
      map.putBoolean("isAnalyzerAttached", true)
      map.putBoolean("isFixedFocus", true)
      map.putDouble("meanLuminance", 0.42)
      map.putDouble("shadowClippingRatio", 0.05)
      map.putDouble("highlightClippingRatio", 0.12)
      map.putInt("sampleCount", 76800)
      map.putDouble("timestampMs", 888.0)
    }
  }

  @Test
  fun `toWritableMap maps ResolvedVideoConfig, AudioInputsSnapshot, and ProShootingPreset`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = CameraCapabilityMapper(mapFactory = { map }, arrayFactory = { array })

    mapper.toWritableMap(
        ResolvedVideoConfig(
            cameraId = "0",
            resolution = VideoResolutionPreset.UHD_4K,
            fps = 60,
            stabilizationMode = VideoStabilizationMode.OIS_EIS,
            codec = VideoCodec.HEVC,
            bitrateTier = VideoBitrateTier.PRO,
            targetBitrateBps = 135_000_000,
            hdrMode = VideoHdrMode.HLG10,
            audioInputId = "device_42",
        ),
    )

    mapper.toWritableMap(
        AudioInputsSnapshot(
            devices =
                listOf(
                    AudioInputDeviceInfo(
                        id = "device_42",
                        deviceId = 42,
                        name = "USB-C Mic",
                        type = AudioInputType.USB,
                        isExternal = true,
                        isDefault = false,
                    ),
                ),
            selectedInputId = "device_42",
            activeInputId = "device_42",
            activeInputType = AudioInputType.USB,
            activeInputName = "USB-C Mic",
            hasExternalMic = true,
            fallbackToBuiltin = false,
            timestampMs = 500L,
        ),
    )

    mapper.toWritableMap(
        ProShootingPreset(
            id = "preset_1",
            name = "Cinema 4K",
            createdAtMs = 100L,
            updatedAtMs = 200L,
            cameraSettings = ProPresetCameraSettings(cameraId = "0", manualIso = 100),
            videoSettings = ProPresetVideoSettings(resolution = "4K", fps = 24, hdrMode = "HLG10"),
        ),
    )

    verify {
      map.putString("resolution", "4K")
      map.putInt("fps", 60)
      map.putString("codec", "HEVC")
      map.putInt("targetBitrateBps", 135_000_000)
      map.putString("hdrMode", "HLG10")
      map.putBoolean("hasExternalMic", true)
      map.putString("activeInputType", "USB")
      map.putString("id", "preset_1")
      map.putString("name", "Cinema 4K")
    }
  }
}
