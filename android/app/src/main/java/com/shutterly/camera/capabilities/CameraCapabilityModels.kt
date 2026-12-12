package com.shutterly.camera.capabilities

/** Dimensions and megapixel summary for an image or sensor array size. */
data class SizeInfo(
    val width: Int,
    val height: Int,
    val megapixels: Double,
)

data class IntRangeInfo(val min: Int, val max: Int)

data class LongRangeInfo(val min: Long, val max: Long)

data class FloatRangeInfo(val min: Float, val max: Float)

/** Supported output sizes for a single image/stream format. */
data class FormatStreamCapabilities(
    val formatCode: Int,
    val formatName: String,
    val outputCount: Int,
    val maxResolution: SizeInfo?,
    val minResolution: SizeInfo?,
    val highResolutionCount: Int,
    val maxHighResolution: SizeInfo?,
    val sampleResolutions: List<SizeInfo>,
    val resolutions: List<SizeInfo> = sampleResolutions,
)

/** Manual exposure, focus, white balance, stabilization, and zoom capability ranges. */
data class ManualSensorCapabilities(
    val isoRange: IntRangeInfo?,
    val exposureTimeRangeNs: LongRangeInfo?,
    val maxAnalogSensitivity: Int?,
    val focusDistanceCalibration: String,
    val minimumFocusDistanceDiopters: Float?,
    val hyperfocalDistanceDiopters: Float?,
    val exposureCompensationRange: IntRangeInfo?,
    val exposureCompensationStep: Double?,
    val zoomRatioRange: FloatRangeInfo?,
    val aeModes: List<String>,
    val afModes: List<String>,
    val awbModes: List<String>,
    val opticalStabilizationModes: List<String>,
    val videoStabilizationModes: List<String>,
    val colorCorrectionModes: List<String> = emptyList(),
    val colorTemperatureRange: IntRangeInfo? = null,
    val aeLockAvailable: Boolean = false,
    val awbLockAvailable: Boolean = false,
    val aeTargetFpsRanges: List<IntRangeInfo> = emptyList(),
    val supportsManualWhiteBalance: Boolean = false,
    val supportsColorTemperature: Boolean = false,
)

/** Supported video recording resolution, FPS, stabilization, codec, and HDR profile summary. */
data class VideoCapabilitiesSummary(
    val supportedQualities: List<String> = emptyList(),
    val supportedResolutions: List<SizeInfo> = emptyList(),
    val aeTargetFpsRanges: List<IntRangeInfo> = emptyList(),
    val supportedFrameRates: List<Int> = emptyList(),
    val highSpeedFpsRanges: List<IntRangeInfo> = emptyList(),
    val stabilizationModes: List<String> = emptyList(),
    val supportsVideoStabilization: Boolean = false,
    val supportsOpticalStabilization: Boolean = false,
    val supportedCodecs: List<String> = emptyList(),
    val supportedDynamicRangeProfiles: List<String> = emptyList(),
    val supportsTenBitHdr: Boolean = false,
    val recommendedTenBitProfile: String? = null,
)

/** CameraX vendor extension support status for a single ExtensionMode. */
data class CameraExtensionStatus(
    val mode: String,
    val modeCode: Int,
    val supported: Boolean,
)

/** Complete Camera2 + CameraX capability profile for a logical or physical camera ID. */
data class CameraDeviceCapability(
    val cameraId: String,
    val listedInCameraIdList: Boolean,
    val isPhysicalOnly: Boolean,
    val parentLogicalIds: List<String>,
    val lensFacing: String,
    val hardwareLevel: String,
    val isLogicalMultiCamera: Boolean,
    val physicalCameraIds: List<String>,
    val sensorOrientation: Int,
    val focalLengthsMm: List<Float>,
    val aperturesFNumber: List<Float>,
    val sensorPhysicalSizeMm: List<Float>?,
    val pixelArraySize: SizeInfo?,
    val activeArraySize: SizeInfo?,
    val capabilities: List<String>,
    val supportsRaw: Boolean,
    val supportsManualSensor: Boolean,
    val supportsManualPostProcessing: Boolean,
    val supportsReadSensorSettings: Boolean,
    val supportsBurstCapture: Boolean,
    val supportsTenBitDynamicRange: Boolean,
    val supportsUltraHighResolution: Boolean,
    val streamCapabilities: List<FormatStreamCapabilities>,
    val maxResolutionStreamCapabilities: List<FormatStreamCapabilities>,
    val manualSensor: ManualSensorCapabilities,
    val cameraXExtensions: List<CameraExtensionStatus>,
    val inspectionError: String? = null,
    val hasFlashUnit: Boolean = false,
    val supportsOpticalStabilization: Boolean = false,
    val oisSupportedPhysicalCameraIds: List<String> = emptyList(),
    val supportedStillFormats: List<String> = emptyList(),
    val supportsHeif: Boolean = false,
    val videoCapabilities: VideoCapabilitiesSummary? = null,
)

/** Device-wide snapshot of all enumerated cameras and CameraX extension readiness. */
data class CameraCapabilityMatrixSnapshot(
    val generatedAtMs: Long,
    val deviceManufacturer: String,
    val deviceModel: String,
    val sdkInt: Int,
    val logicalCameraIdCount: Int,
    val totalEnumeratedCameraCount: Int,
    val cameraXAvailable: Boolean,
    val cameraXExtensionsAvailable: Boolean,
    val cameraXError: String?,
    val cameras: List<CameraDeviceCapability>,
)
