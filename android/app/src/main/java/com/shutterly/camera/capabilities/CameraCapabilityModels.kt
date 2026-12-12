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
)

/** Manual exposure, focus, stabilization, and zoom capability ranges. */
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
