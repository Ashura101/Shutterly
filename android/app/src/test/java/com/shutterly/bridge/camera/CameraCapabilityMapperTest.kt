package com.shutterly.bridge.camera

import com.facebook.react.bridge.WritableArray
import com.facebook.react.bridge.WritableMap
import com.shutterly.camera.CameraPreviewStatus
import com.shutterly.camera.SmokeCaptureResult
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
}
