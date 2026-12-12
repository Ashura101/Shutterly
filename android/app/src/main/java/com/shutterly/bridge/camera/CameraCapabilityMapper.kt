package com.shutterly.bridge.camera

import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.WritableArray
import com.facebook.react.bridge.WritableMap
import com.shutterly.camera.AudioInputDeviceInfo
import com.shutterly.camera.AudioInputsSnapshot
import com.shutterly.camera.BurstCaptureEvent
import com.shutterly.camera.BurstCaptureResult
import com.shutterly.camera.BurstCaptureStatus
import com.shutterly.camera.CameraExposureState
import com.shutterly.camera.CameraFlashState
import com.shutterly.camera.CameraFocusStateResult
import com.shutterly.camera.CameraPreviewStatus
import com.shutterly.camera.CameraStateChangedEvent
import com.shutterly.camera.CameraZoomState
import com.shutterly.camera.DeviceOrientationSample
import com.shutterly.camera.FocusStateChangedEvent
import com.shutterly.camera.HistogramUpdatedEvent
import com.shutterly.camera.MonitoringStatus
import com.shutterly.camera.PhotoCaptureResult
import com.shutterly.camera.ProControlState
import com.shutterly.camera.ProTelemetryEvent
import com.shutterly.camera.ResolvedVideoConfig
import com.shutterly.camera.RggbGains
import com.shutterly.camera.ShutterEvent
import com.shutterly.camera.SmokeCaptureResult
import com.shutterly.camera.StillCaptureConfig
import com.shutterly.camera.VideoRecordingEvent
import com.shutterly.camera.VideoRecordingResult
import com.shutterly.camera.VideoRecordingStatus
import com.shutterly.camera.ZoomChangedEvent
import com.shutterly.media.CameraPreferences
import com.shutterly.media.PreservedExifMetadata
import com.shutterly.media.ProPresetCameraSettings
import com.shutterly.media.ProPresetVideoSettings
import com.shutterly.media.ProShootingPreset
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import com.shutterly.camera.capabilities.CameraDeviceCapability
import com.shutterly.camera.capabilities.CameraExtensionStatus
import com.shutterly.camera.capabilities.FloatRangeInfo
import com.shutterly.camera.capabilities.FormatStreamCapabilities
import com.shutterly.camera.capabilities.IntRangeInfo
import com.shutterly.camera.capabilities.LongRangeInfo
import com.shutterly.camera.capabilities.ManualSensorCapabilities
import com.shutterly.camera.capabilities.SizeInfo
import com.shutterly.camera.capabilities.VideoCapabilitiesSummary

/** Maps [com.shutterly.camera] models into React Native [WritableMap] bridge payloads. */
class CameraCapabilityMapper(
    private val mapFactory: () -> WritableMap = { Arguments.createMap() },
    private val arrayFactory: () -> WritableArray = { Arguments.createArray() },
) {

  fun toWritableMap(sample: DeviceOrientationSample): WritableMap {
    val map = mapFactory()
    map.putDouble("rollDegrees", sample.rollDegrees)
    map.putDouble("levelOffsetDegrees", sample.levelOffsetDegrees)
    map.putInt("orientationDegrees", sample.orientationDegrees)
    map.putBoolean("isFlat", sample.isFlat)
    map.putBoolean("isLevel", sample.isLevel)
    map.putDouble("timestampMs", sample.timestampMs.toDouble())
    return map
  }

  fun toWritableMap(snapshot: CameraCapabilityMatrixSnapshot): WritableMap {
    val map = mapFactory()
    map.putDouble("generatedAtMs", snapshot.generatedAtMs.toDouble())
    map.putString("deviceManufacturer", snapshot.deviceManufacturer)
    map.putString("deviceModel", snapshot.deviceModel)
    map.putInt("sdkInt", snapshot.sdkInt)
    map.putInt("logicalCameraIdCount", snapshot.logicalCameraIdCount)
    map.putInt("totalEnumeratedCameraCount", snapshot.totalEnumeratedCameraCount)
    map.putBoolean("cameraXAvailable", snapshot.cameraXAvailable)
    map.putBoolean("cameraXExtensionsAvailable", snapshot.cameraXExtensionsAvailable)
    if (snapshot.cameraXError != null) {
      map.putString("cameraXError", snapshot.cameraXError)
    }

    val camerasArray = arrayFactory()
    snapshot.cameras.forEach { camera -> camerasArray.pushMap(toWritableMap(camera)) }
    map.putArray("cameras", camerasArray)
    return map
  }

  fun toWritableMap(status: CameraPreviewStatus): WritableMap {
    val map = mapFactory()
    map.putBoolean("isPreviewActive", status.isPreviewActive)
    if (status.activeCameraId != null) {
      map.putString("activeCameraId", status.activeCameraId)
    }
    if (status.lensFacing != null) {
      map.putString("lensFacing", status.lensFacing)
    }
    map.putBoolean("hasAttachedSurface", status.hasAttachedSurface)
    map.putBoolean("hasBoundImageCapture", status.hasBoundImageCapture)
    map.putBoolean("hasBoundVideoCapture", status.hasBoundVideoCapture)
    map.putBoolean("hasBoundImageAnalysis", status.hasBoundImageAnalysis)
    map.putString("sessionState", status.sessionState)
    map.putString("activeCaptureFormat", status.activeCaptureFormat)
    map.putBoolean("isFullResStillMode", status.isFullResStillMode)
    return map
  }

  fun toWritableMap(result: SmokeCaptureResult): WritableMap {
    val map = mapFactory()
    map.putString("filePath", result.filePath)
    map.putDouble("fileSizeBytes", result.fileSizeBytes.toDouble())
    map.putInt("width", result.width)
    map.putInt("height", result.height)
    map.putDouble("captureDurationMs", result.captureDurationMs.toDouble())
    map.putString("cameraId", result.cameraId)
    return map
  }

  fun toWritableMap(zoomState: CameraZoomState): WritableMap {
    val map = mapFactory()
    map.putString("cameraId", zoomState.cameraId)
    map.putDouble("zoomRatio", zoomState.zoomRatio.toDouble())
    map.putDouble("linearZoom", zoomState.linearZoom.toDouble())
    map.putDouble("minZoomRatio", zoomState.minZoomRatio.toDouble())
    map.putDouble("maxZoomRatio", zoomState.maxZoomRatio.toDouble())
    map.putBoolean("isFixedFocus", zoomState.isFixedFocus)
    return map
  }

  fun toWritableMap(focusResult: CameraFocusStateResult): WritableMap {
    val map = mapFactory()
    map.putString("cameraId", focusResult.cameraId)
    map.putString("state", focusResult.state.name)
    focusResult.normalizedX?.let { map.putDouble("normalizedX", it.toDouble()) }
    focusResult.normalizedY?.let { map.putDouble("normalizedY", it.toDouble()) }
    map.putBoolean("isFixedFocus", focusResult.isFixedFocus)
    focusResult.isFocusSuccessful?.let { map.putBoolean("isFocusSuccessful", it) }
    map.putBoolean("aeMetered", focusResult.aeMetered)
    return map
  }

  fun toWritableMap(exposureState: CameraExposureState): WritableMap {
    val map = mapFactory()
    map.putString("cameraId", exposureState.cameraId)
    map.putInt("exposureCompensationIndex", exposureState.exposureCompensationIndex)
    map.putInt("minIndex", exposureState.minIndex)
    map.putInt("maxIndex", exposureState.maxIndex)
    map.putDouble("stepEv", exposureState.stepEv)
    map.putDouble("exposureCompensationEv", exposureState.exposureCompensationEv)
    map.putBoolean("isSupported", exposureState.isSupported)
    return map
  }

  fun toWritableMap(flashState: CameraFlashState): WritableMap {
    val map = mapFactory()
    map.putString("cameraId", flashState.cameraId)
    map.putString("requestedMode", flashState.requestedMode.name)
    map.putString("activeMode", flashState.activeMode.name)
    map.putBoolean("hasFlashUnit", flashState.hasFlashUnit)
    map.putBoolean("isTorchEnabled", flashState.isTorchEnabled)
    return map
  }

  fun toWritableMap(event: CameraStateChangedEvent): WritableMap {
    val map = mapFactory()
    map.putString("sessionState", event.sessionState)
    map.putBoolean("isPreviewActive", event.isPreviewActive)
    event.activeCameraId?.let { map.putString("activeCameraId", it) }
    event.lensFacing?.let { map.putString("lensFacing", it) }
    map.putBoolean("hasAttachedSurface", event.hasAttachedSurface)
    map.putBoolean("hasBoundImageCapture", event.hasBoundImageCapture)
    map.putBoolean("hasBoundVideoCapture", event.hasBoundVideoCapture)
    map.putBoolean("hasBoundImageAnalysis", event.hasBoundImageAnalysis)
    map.putString("activeCaptureFormat", event.activeCaptureFormat)
    map.putBoolean("isFullResStillMode", event.isFullResStillMode)
    event.errorCode?.let { map.putString("errorCode", it) }
    event.errorMessage?.let { map.putString("errorMessage", it) }
    event.recoverable?.let { map.putBoolean("recoverable", it) }
    event.recoveryAttempt?.let { map.putInt("recoveryAttempt", it) }
    map.putDouble("timestampMs", event.timestampMs.toDouble())
    return map
  }

  fun toWritableMap(event: FocusStateChangedEvent): WritableMap {
    val map = mapFactory()
    event.cameraId?.let { map.putString("cameraId", it) }
    map.putString("state", event.state)
    event.normalizedX?.let { map.putDouble("normalizedX", it) }
    event.normalizedY?.let { map.putDouble("normalizedY", it) }
    map.putBoolean("isFixedFocus", event.isFixedFocus)
    event.isFocusSuccessful?.let { map.putBoolean("isFocusSuccessful", it) }
    map.putBoolean("aeMetered", event.aeMetered)
    map.putDouble("timestampMs", event.timestampMs.toDouble())
    return map
  }

  fun toWritableMap(event: ZoomChangedEvent): WritableMap {
    val map = mapFactory()
    map.putString("cameraId", event.cameraId)
    map.putDouble("zoomRatio", event.zoomRatio)
    map.putDouble("linearZoom", event.linearZoom)
    map.putDouble("minZoomRatio", event.minZoomRatio)
    map.putDouble("maxZoomRatio", event.maxZoomRatio)
    map.putBoolean("isFixedFocus", event.isFixedFocus)
    map.putDouble("timestampMs", event.timestampMs.toDouble())
    return map
  }

  fun toWritableMap(result: PhotoCaptureResult): WritableMap {
    val map = mapFactory()
    map.putString("mediaUri", result.mediaUri)
    result.thumbnailUri?.let { map.putString("thumbnailUri", it) }
    map.putInt("thumbnailWidth", result.thumbnailWidth)
    map.putInt("thumbnailHeight", result.thumbnailHeight)
    map.putString("displayName", result.displayName)
    map.putString("relativePath", result.relativePath)
    map.putDouble("fileSizeBytes", result.fileSizeBytes.toDouble())
    map.putInt("width", result.width)
    map.putInt("height", result.height)
    map.putDouble("captureDurationMs", result.captureDurationMs.toDouble())
    map.putDouble("capturedAtMs", result.capturedAtMs.toDouble())
    map.putString("cameraId", result.cameraId)
    map.putString("lensFacing", result.lensFacing)
    map.putString("aspectRatio", result.aspectRatio)
    map.putString("flashMode", result.flashMode.name)
    map.putMap("exif", toWritableMap(result.exif))
    map.putString("mimeType", result.mimeType)
    map.putString("captureFormat", result.captureFormat.name)
    if (result.captureGroupId.isNotEmpty()) {
      map.putString("captureGroupId", result.captureGroupId)
    }
    result.rawMediaUri?.let { map.putString("rawMediaUri", it) }
    result.rawDisplayName?.let { map.putString("rawDisplayName", it) }
    result.rawFileSizeBytes?.let { map.putDouble("rawFileSizeBytes", it.toDouble()) }
    result.rawWidth?.let { map.putInt("rawWidth", it) }
    result.rawHeight?.let { map.putInt("rawHeight", it) }
    return map
  }

  fun toWritableMap(config: StillCaptureConfig): WritableMap {
    val map = mapFactory()
    map.putString("format", config.format.name)
    map.putBoolean("proPhotoMode", config.proPhotoMode)
    map.putBoolean("fullResolution", config.fullResolution)
    config.targetResolution?.let { map.putMap("targetResolution", toWritableMap(it)) }
    map.putString("aspectRatio", config.aspectRatio)
    map.putBoolean("requiresFullResStillBinding", config.requiresFullResStillBinding)
    return map
  }

  fun toWritableMap(status: BurstCaptureStatus): WritableMap {
    val map = mapFactory()
    status.burstId?.let { map.putString("burstId", it) }
    map.putString("state", status.state.name)
    status.cameraId?.let { map.putString("cameraId", it) }
    status.lensFacing?.let { map.putString("lensFacing", it) }
    map.putString("captureFormat", status.captureFormat.name)
    map.putBoolean("isActive", status.isActive)
    map.putInt("framesCaptured", status.framesCaptured)
    map.putInt("framesSaved", status.framesSaved)
    map.putInt("failedFrames", status.failedFrames)
    map.putInt("inFlightCaptures", status.inFlightCaptures)
    map.putInt("inFlightSaves", status.inFlightSaves)
    map.putInt("maxFrames", status.maxFrames)
    status.latestMediaUri?.let { map.putString("latestMediaUri", it) }
    status.latestThumbnailUri?.let { map.putString("latestThumbnailUri", it) }
    status.errorMessage?.let { map.putString("errorMessage", it) }
    return map
  }

  fun toWritableMap(event: BurstCaptureEvent): WritableMap {
    val map = mapFactory()
    map.putString("burstId", event.burstId)
    map.putString("state", event.state.name)
    map.putString("cameraId", event.cameraId)
    map.putString("lensFacing", event.lensFacing)
    map.putString("captureFormat", event.captureFormat.name)
    map.putBoolean("isActive", event.isActive)
    map.putInt("framesCaptured", event.framesCaptured)
    map.putInt("framesSaved", event.framesSaved)
    map.putInt("failedFrames", event.failedFrames)
    map.putInt("inFlightCaptures", event.inFlightCaptures)
    map.putInt("inFlightSaves", event.inFlightSaves)
    map.putInt("maxFrames", event.maxFrames)
    event.latestMediaUri?.let { map.putString("latestMediaUri", it) }
    event.latestThumbnailUri?.let { map.putString("latestThumbnailUri", it) }
    event.errorMessage?.let { map.putString("errorMessage", it) }
    map.putDouble("timestampMs", event.timestampMs.toDouble())
    return map
  }

  fun toWritableMap(result: BurstCaptureResult): WritableMap {
    val map = mapFactory()
    map.putString("burstId", result.burstId)
    map.putString("state", result.state.name)
    map.putString("cameraId", result.cameraId)
    map.putString("lensFacing", result.lensFacing)
    map.putString("captureFormat", result.captureFormat.name)
    map.putInt("framesRequested", result.framesRequested)
    map.putInt("framesCaptured", result.framesCaptured)
    map.putInt("framesSaved", result.framesSaved)
    map.putInt("failedFrames", result.failedFrames)
    map.putDouble("durationMs", result.durationMs.toDouble())
    val itemsArray = arrayFactory()
    result.items.forEach { item -> itemsArray.pushMap(toWritableMap(item)) }
    map.putArray("items", itemsArray)
    return map
  }

  fun toWritableMap(exif: PreservedExifMetadata): WritableMap {
    val map = mapFactory()
    map.putInt("orientation", exif.orientation)
    map.putInt("rotationDegrees", exif.rotationDegrees)
    exif.dateTimeOriginal?.let { map.putString("dateTimeOriginal", it) }
    exif.focalLengthMm?.let { map.putDouble("focalLengthMm", it) }
    exif.apertureFNumber?.let { map.putDouble("apertureFNumber", it) }
    exif.iso?.let { map.putInt("iso", it) }
    exif.exposureTimeSec?.let { map.putDouble("exposureTimeSec", it) }
    exif.make?.let { map.putString("make", it) }
    exif.model?.let { map.putString("model", it) }
    exif.lensModel?.let { map.putString("lensModel", it) }
    exif.software?.let { map.putString("software", it) }
    return map
  }

  fun toWritableMap(preferences: CameraPreferences): WritableMap {
    val map = mapFactory()
    preferences.activeCameraId?.let { map.putString("activeCameraId", it) }
    map.putString("lensFacing", preferences.lensFacing)
    map.putString("aspectRatio", preferences.aspectRatio)
    map.putInt("timerSeconds", preferences.timerSeconds)
    map.putString("flashMode", preferences.flashMode)
    map.putBoolean("gridEnabled", preferences.gridEnabled)
    map.putBoolean("levelEnabled", preferences.levelEnabled)
    return map
  }

  fun toWritableMap(event: ShutterEvent): WritableMap {
    val map = mapFactory()
    map.putString("cameraId", event.cameraId)
    map.putString("lensFacing", event.lensFacing)
    map.putString("aspectRatio", event.aspectRatio)
    map.putString("flashMode", event.flashMode)
    map.putDouble("timestampMs", event.timestampMs.toDouble())
    return map
  }

  fun toWritableMap(status: VideoRecordingStatus): WritableMap {
    val map = mapFactory()
    map.putString("state", status.state.name)
    status.cameraId?.let { map.putString("cameraId", it) }
    status.lensFacing?.let { map.putString("lensFacing", it) }
    map.putBoolean("isRecording", status.isRecording)
    map.putBoolean("isPaused", status.isPaused)
    map.putBoolean("hasAudio", status.hasAudio)
    map.putBoolean("audioPermissionGranted", status.audioPermissionGranted)
    map.putBoolean("mutedFallback", status.mutedFallback)
    map.putDouble("elapsedDurationMs", status.elapsedDurationMs.toDouble())
    map.putDouble("bytesWritten", status.bytesWritten.toDouble())
    status.outputUri?.let { map.putString("outputUri", it) }
    status.errorCode?.let { map.putString("errorCode", it) }
    status.errorMessage?.let { map.putString("errorMessage", it) }
    status.activeAudioInputId?.let { map.putString("activeAudioInputId", it) }
    status.activeAudioInputName?.let { map.putString("activeAudioInputName", it) }
    status.activeAudioInputType?.let { map.putString("activeAudioInputType", it) }
    map.putBoolean("audioFallbackToBuiltin", status.audioFallbackToBuiltin)
    return map
  }

  fun toWritableMap(result: VideoRecordingResult): WritableMap {
    val map = mapFactory()
    map.putString("mediaUri", result.mediaUri)
    result.thumbnailUri?.let { map.putString("thumbnailUri", it) }
    map.putInt("thumbnailWidth", result.thumbnailWidth)
    map.putInt("thumbnailHeight", result.thumbnailHeight)
    map.putString("displayName", result.displayName)
    map.putString("relativePath", result.relativePath)
    map.putDouble("fileSizeBytes", result.fileSizeBytes.toDouble())
    map.putInt("width", result.width)
    map.putInt("height", result.height)
    map.putDouble("durationMs", result.durationMs.toDouble())
    map.putBoolean("hasAudio", result.hasAudio)
    map.putBoolean("audioPermissionGranted", result.audioPermissionGranted)
    map.putBoolean("mutedFallback", result.mutedFallback)
    map.putDouble("recordedAtMs", result.recordedAtMs.toDouble())
    map.putString("cameraId", result.cameraId)
    map.putString("lensFacing", result.lensFacing)
    result.activeAudioInputId?.let { map.putString("activeAudioInputId", it) }
    result.activeAudioInputName?.let { map.putString("activeAudioInputName", it) }
    result.activeAudioInputType?.let { map.putString("activeAudioInputType", it) }
    map.putBoolean("audioFallbackToBuiltin", result.audioFallbackToBuiltin)
    return map
  }

  fun toWritableMap(event: VideoRecordingEvent): WritableMap {
    val map = mapFactory()
    map.putString("state", event.state.name)
    event.cameraId?.let { map.putString("cameraId", it) }
    event.lensFacing?.let { map.putString("lensFacing", it) }
    map.putBoolean("isRecording", event.isRecording)
    map.putBoolean("isPaused", event.isPaused)
    map.putBoolean("hasAudio", event.hasAudio)
    map.putBoolean("audioPermissionGranted", event.audioPermissionGranted)
    map.putBoolean("mutedFallback", event.mutedFallback)
    map.putDouble("elapsedDurationMs", event.elapsedDurationMs.toDouble())
    map.putDouble("bytesWritten", event.bytesWritten.toDouble())
    event.outputUri?.let { map.putString("outputUri", it) }
    event.thumbnailUri?.let { map.putString("thumbnailUri", it) }
    event.errorCode?.let { map.putString("errorCode", it) }
    event.errorMessage?.let { map.putString("errorMessage", it) }
    map.putDouble("timestampMs", event.timestampMs.toDouble())
    event.activeAudioInputId?.let { map.putString("activeAudioInputId", it) }
    event.activeAudioInputName?.let { map.putString("activeAudioInputName", it) }
    event.activeAudioInputType?.let { map.putString("activeAudioInputType", it) }
    map.putBoolean("audioFallbackToBuiltin", event.audioFallbackToBuiltin)
    return map
  }

  fun toWritableMap(state: ProControlState): WritableMap {
    val map = mapFactory()
    state.cameraId?.let { map.putString("cameraId", it) }
    map.putString("isoMode", state.isoMode.name)
    state.manualIso?.let { map.putInt("manualIso", it) }
    map.putString("shutterMode", state.shutterMode.name)
    state.manualShutterSpeedNs?.let { map.putDouble("manualShutterSpeedNs", it.toDouble()) }
    map.putString("focusMode", state.focusMode.name)
    state.manualFocusDistanceDiopters?.let {
      map.putDouble("manualFocusDistanceDiopters", it.toDouble())
    }
    map.putString("wbMode", state.wbMode.name)
    state.colorTemperatureKelvin?.let { map.putInt("colorTemperatureKelvin", it) }
    state.rggbGains?.let { map.putMap("rggbGains", toWritableMap(it)) }
    map.putBoolean("afLocked", state.afLocked)
    map.putBoolean("aeLocked", state.aeLocked)
    map.putBoolean("isFixedFocus", state.isFixedFocus)
    map.putBoolean("isManualSensorSupported", state.isManualSensorSupported)
    map.putBoolean("isManualFocusSupported", state.isManualFocusSupported)
    map.putBoolean("isManualWhiteBalanceSupported", state.isManualWhiteBalanceSupported)
    map.putBoolean("isAfLockSupported", state.isAfLockSupported)
    map.putBoolean("isAeLockSupported", state.isAeLockSupported)
    state.activePhysicalCameraId?.let { map.putString("activePhysicalCameraId", it) }
    return map
  }

  fun toWritableMap(gains: RggbGains): WritableMap {
    val map = mapFactory()
    map.putDouble("red", gains.red.toDouble())
    map.putDouble("greenEven", gains.greenEven.toDouble())
    map.putDouble("greenOdd", gains.greenOdd.toDouble())
    map.putDouble("blue", gains.blue.toDouble())
    return map
  }

  fun toWritableMap(event: ProTelemetryEvent): WritableMap {
    val map = mapFactory()
    map.putString("cameraId", event.cameraId)
    event.activePhysicalCameraId?.let { map.putString("activePhysicalCameraId", it) }
    event.activeFocalLengthMm?.let { map.putDouble("activeFocalLengthMm", it) }
    event.activeApertureFNumber?.let { map.putDouble("activeApertureFNumber", it) }
    event.iso?.let { map.putInt("iso", it) }
    event.shutterSpeedNs?.let { map.putDouble("shutterSpeedNs", it.toDouble()) }
    event.focusDistanceDiopters?.let { map.putDouble("focusDistanceDiopters", it) }
    event.colorTemperature?.let { map.putInt("colorTemperature", it) }
    map.putBoolean("afLocked", event.afLocked)
    map.putBoolean("aeLocked", event.aeLocked)
    map.putString("isoMode", event.isoMode)
    map.putString("shutterMode", event.shutterMode)
    map.putString("focusMode", event.focusMode)
    map.putString("wbMode", event.wbMode)
    map.putBoolean("isFixedFocus", event.isFixedFocus)
    event.afState?.let { map.putString("afState", it) }
    event.aeState?.let { map.putString("aeState", it) }
    event.awbState?.let { map.putString("awbState", it) }
    map.putDouble("timestampMs", event.timestampMs.toDouble())
    return map
  }

  private fun toWritableMap(camera: CameraDeviceCapability): WritableMap {
    val map = mapFactory()
    map.putString("cameraId", camera.cameraId)
    map.putBoolean("listedInCameraIdList", camera.listedInCameraIdList)
    map.putBoolean("isPhysicalOnly", camera.isPhysicalOnly)
    map.putArray("parentLogicalIds", stringArray(camera.parentLogicalIds))
    map.putString("lensFacing", camera.lensFacing)
    map.putString("hardwareLevel", camera.hardwareLevel)
    map.putBoolean("isLogicalMultiCamera", camera.isLogicalMultiCamera)
    map.putArray("physicalCameraIds", stringArray(camera.physicalCameraIds))
    map.putInt("sensorOrientation", camera.sensorOrientation)
    map.putArray("focalLengthsMm", floatArray(camera.focalLengthsMm))
    map.putArray("aperturesFNumber", floatArray(camera.aperturesFNumber))
    camera.sensorPhysicalSizeMm?.let { map.putArray("sensorPhysicalSizeMm", floatArray(it)) }
    camera.pixelArraySize?.let { map.putMap("pixelArraySize", toWritableMap(it)) }
    camera.activeArraySize?.let { map.putMap("activeArraySize", toWritableMap(it)) }
    map.putArray("capabilities", stringArray(camera.capabilities))
    map.putBoolean("supportsRaw", camera.supportsRaw)
    map.putBoolean("supportsManualSensor", camera.supportsManualSensor)
    map.putBoolean("supportsManualPostProcessing", camera.supportsManualPostProcessing)
    map.putBoolean("supportsReadSensorSettings", camera.supportsReadSensorSettings)
    map.putBoolean("supportsBurstCapture", camera.supportsBurstCapture)
    map.putBoolean("supportsTenBitDynamicRange", camera.supportsTenBitDynamicRange)
    map.putBoolean("supportsUltraHighResolution", camera.supportsUltraHighResolution)

    val streamArray = arrayFactory()
    camera.streamCapabilities.forEach { streamArray.pushMap(toWritableMap(it)) }
    map.putArray("streamCapabilities", streamArray)

    val maxResStreamArray = arrayFactory()
    camera.maxResolutionStreamCapabilities.forEach { maxResStreamArray.pushMap(toWritableMap(it)) }
    map.putArray("maxResolutionStreamCapabilities", maxResStreamArray)

    map.putMap("manualSensor", toWritableMap(camera.manualSensor))

    val extArray = arrayFactory()
    camera.cameraXExtensions.forEach { extArray.pushMap(toWritableMap(it)) }
    map.putArray("cameraXExtensions", extArray)

    if (camera.inspectionError != null) {
      map.putString("inspectionError", camera.inspectionError)
    }
    map.putBoolean("hasFlashUnit", camera.hasFlashUnit)
    map.putBoolean("supportsOpticalStabilization", camera.supportsOpticalStabilization)
    map.putArray(
        "oisSupportedPhysicalCameraIds",
        stringArray(camera.oisSupportedPhysicalCameraIds),
    )
    map.putArray("supportedStillFormats", stringArray(camera.supportedStillFormats))
    map.putBoolean("supportsHeif", camera.supportsHeif)
    camera.videoCapabilities?.let { map.putMap("videoCapabilities", toWritableMap(it)) }

    return map
  }

  private fun toWritableMap(stream: FormatStreamCapabilities): WritableMap {
    val map = mapFactory()
    map.putInt("formatCode", stream.formatCode)
    map.putString("formatName", stream.formatName)
    map.putInt("outputCount", stream.outputCount)
    stream.maxResolution?.let { map.putMap("maxResolution", toWritableMap(it)) }
    stream.minResolution?.let { map.putMap("minResolution", toWritableMap(it)) }
    map.putInt("highResolutionCount", stream.highResolutionCount)
    stream.maxHighResolution?.let { map.putMap("maxHighResolution", toWritableMap(it)) }

    val samples = arrayFactory()
    stream.sampleResolutions.forEach { samples.pushMap(toWritableMap(it)) }
    map.putArray("sampleResolutions", samples)

    val allSizes = arrayFactory()
    stream.resolutions.forEach { allSizes.pushMap(toWritableMap(it)) }
    map.putArray("resolutions", allSizes)
    return map
  }

  private fun toWritableMap(manual: ManualSensorCapabilities): WritableMap {
    val map = mapFactory()
    manual.isoRange?.let { map.putMap("isoRange", toWritableMap(it)) }
    manual.exposureTimeRangeNs?.let { map.putMap("exposureTimeRangeNs", toWritableMap(it)) }
    manual.maxAnalogSensitivity?.let { map.putInt("maxAnalogSensitivity", it) }
    map.putString("focusDistanceCalibration", manual.focusDistanceCalibration)
    manual.minimumFocusDistanceDiopters?.let {
      map.putDouble("minimumFocusDistanceDiopters", it.toDouble())
    }
    manual.hyperfocalDistanceDiopters?.let {
      map.putDouble("hyperfocalDistanceDiopters", it.toDouble())
    }
    manual.exposureCompensationRange?.let {
      map.putMap("exposureCompensationRange", toWritableMap(it))
    }
    manual.exposureCompensationStep?.let { map.putDouble("exposureCompensationStep", it) }
    manual.zoomRatioRange?.let { map.putMap("zoomRatioRange", toWritableMap(it)) }
    map.putArray("aeModes", stringArray(manual.aeModes))
    map.putArray("afModes", stringArray(manual.afModes))
    map.putArray("awbModes", stringArray(manual.awbModes))
    map.putArray("opticalStabilizationModes", stringArray(manual.opticalStabilizationModes))
    map.putArray("videoStabilizationModes", stringArray(manual.videoStabilizationModes))
    map.putArray("colorCorrectionModes", stringArray(manual.colorCorrectionModes))
    manual.colorTemperatureRange?.let { map.putMap("colorTemperatureRange", toWritableMap(it)) }
    map.putBoolean("aeLockAvailable", manual.aeLockAvailable)
    map.putBoolean("awbLockAvailable", manual.awbLockAvailable)
    map.putArray("aeTargetFpsRanges", intRangeArray(manual.aeTargetFpsRanges))
    map.putBoolean("supportsManualWhiteBalance", manual.supportsManualWhiteBalance)
    map.putBoolean("supportsColorTemperature", manual.supportsColorTemperature)
    return map
  }

  private fun toWritableMap(video: VideoCapabilitiesSummary): WritableMap {
    val map = mapFactory()
    map.putArray("supportedQualities", stringArray(video.supportedQualities))
    val resArray = arrayFactory()
    video.supportedResolutions.forEach { resArray.pushMap(toWritableMap(it)) }
    map.putArray("supportedResolutions", resArray)
    map.putArray("aeTargetFpsRanges", intRangeArray(video.aeTargetFpsRanges))
    map.putArray("supportedFrameRates", intArray(video.supportedFrameRates))
    map.putArray("highSpeedFpsRanges", intRangeArray(video.highSpeedFpsRanges))
    map.putArray("stabilizationModes", stringArray(video.stabilizationModes))
    map.putBoolean("supportsVideoStabilization", video.supportsVideoStabilization)
    map.putBoolean("supportsOpticalStabilization", video.supportsOpticalStabilization)
    map.putArray("supportedCodecs", stringArray(video.supportedCodecs))
    map.putArray("supportedDynamicRangeProfiles", stringArray(video.supportedDynamicRangeProfiles))
    map.putBoolean("supportsTenBitHdr", video.supportsTenBitHdr)
    video.recommendedTenBitProfile?.let { map.putString("recommendedTenBitProfile", it) }
    return map
  }

  private fun toWritableMap(ext: CameraExtensionStatus): WritableMap {
    val map = mapFactory()
    map.putString("mode", ext.mode)
    map.putInt("modeCode", ext.modeCode)
    map.putBoolean("supported", ext.supported)
    return map
  }

  private fun toWritableMap(size: SizeInfo): WritableMap {
    val map = mapFactory()
    map.putInt("width", size.width)
    map.putInt("height", size.height)
    map.putDouble("megapixels", size.megapixels)
    return map
  }

  private fun toWritableMap(range: IntRangeInfo): WritableMap {
    val map = mapFactory()
    map.putInt("min", range.min)
    map.putInt("max", range.max)
    return map
  }

  private fun toWritableMap(range: LongRangeInfo): WritableMap {
    val map = mapFactory()
    map.putDouble("min", range.min.toDouble())
    map.putDouble("max", range.max.toDouble())
    return map
  }

  private fun toWritableMap(range: FloatRangeInfo): WritableMap {
    val map = mapFactory()
    map.putDouble("min", range.min.toDouble())
    map.putDouble("max", range.max.toDouble())
    return map
  }

  fun toWritableMap(status: MonitoringStatus): WritableMap {
    val map = mapFactory()
    map.putBoolean("histogramEnabled", status.histogramEnabled)
    map.putBoolean("rgbHistogramEnabled", status.rgbHistogramEnabled)
    map.putBoolean("focusPeakingEnabled", status.focusPeakingEnabled)
    map.putBoolean("focusPeakingActive", status.focusPeakingActive)
    map.putString("focusPeakingColor", status.focusPeakingColor.name)
    map.putDouble("focusPeakingSensitivity", status.focusPeakingSensitivity.toDouble())
    map.putBoolean("zebraEnabled", status.zebraEnabled)
    map.putDouble("zebraThreshold", status.zebraThreshold.toDouble())
    map.putBoolean("isAnalyzerAttached", status.isAnalyzerAttached)
    map.putBoolean("isFixedFocus", status.isFixedFocus)
    return map
  }

  fun toWritableMap(event: HistogramUpdatedEvent): WritableMap {
    val map = mapFactory()
    map.putString("cameraId", event.cameraId)
    map.putArray("bins", doubleArray(event.bins))
    event.redBins?.let { map.putArray("redBins", doubleArray(it)) }
    event.greenBins?.let { map.putArray("greenBins", doubleArray(it)) }
    event.blueBins?.let { map.putArray("blueBins", doubleArray(it)) }
    map.putDouble("meanLuminance", event.meanLuminance)
    map.putDouble("shadowClippingRatio", event.shadowClippingRatio)
    map.putDouble("highlightClippingRatio", event.highlightClippingRatio)
    map.putInt("sampleCount", event.sampleCount)
    map.putDouble("timestampMs", event.timestampMs.toDouble())
    return map
  }

  fun toWritableMap(config: ResolvedVideoConfig): WritableMap {
    val map = mapFactory()
    config.cameraId?.let { map.putString("cameraId", it) }
    map.putString("resolution", config.resolution.wireName)
    map.putInt("fps", config.fps)
    map.putString("stabilizationMode", config.stabilizationMode.name)
    map.putString("codec", config.codec.name)
    map.putString("bitrateTier", config.bitrateTier.name)
    map.putInt("targetBitrateBps", config.targetBitrateBps)
    map.putString("hdrMode", config.hdrMode.name)
    map.putString("audioInputId", config.audioInputId)
    map.putArray("supportedResolutions", stringArray(config.supportedResolutions.map { it.wireName }))
    map.putArray("supportedFrameRates", intArray(config.supportedFrameRates))
    map.putArray(
        "supportedStabilizationModes",
        stringArray(config.supportedStabilizationModes.map { it.name }),
    )
    map.putArray("supportedCodecs", stringArray(config.supportedCodecs.map { it.name }))
    map.putArray("supportedHdrModes", stringArray(config.supportedHdrModes.map { it.name }))
    return map
  }

  fun toWritableMap(snapshot: AudioInputsSnapshot): WritableMap {
    val map = mapFactory()
    val devicesArray = arrayFactory()
    snapshot.devices.forEach { devicesArray.pushMap(toWritableMap(it)) }
    map.putArray("devices", devicesArray)
    map.putString("selectedInputId", snapshot.selectedInputId)
    map.putString("activeInputId", snapshot.activeInputId)
    map.putString("activeInputType", snapshot.activeInputType.name)
    map.putString("activeInputName", snapshot.activeInputName)
    map.putBoolean("hasExternalMic", snapshot.hasExternalMic)
    map.putBoolean("fallbackToBuiltin", snapshot.fallbackToBuiltin)
    map.putDouble("timestampMs", snapshot.timestampMs.toDouble())
    return map
  }

  fun toWritableMap(device: AudioInputDeviceInfo): WritableMap {
    val map = mapFactory()
    map.putString("id", device.id)
    device.deviceId?.let { map.putInt("deviceId", it) }
    map.putString("name", device.name)
    map.putString("type", device.type.name)
    map.putBoolean("isExternal", device.isExternal)
    map.putBoolean("isDefault", device.isDefault)
    map.putArray("sampleRates", intArray(device.sampleRates))
    map.putArray("channelCounts", intArray(device.channelCounts))
    return map
  }

  fun toWritableMap(preset: ProShootingPreset): WritableMap {
    val map = mapFactory()
    map.putString("id", preset.id)
    map.putString("name", preset.name)
    map.putDouble("createdAtMs", preset.createdAtMs.toDouble())
    map.putDouble("updatedAtMs", preset.updatedAtMs.toDouble())
    map.putMap("cameraSettings", toWritableMap(preset.cameraSettings))
    map.putMap("videoSettings", toWritableMap(preset.videoSettings))
    return map
  }

  fun toWritableArray(presets: List<ProShootingPreset>): WritableArray =
      arrayFactory().apply { presets.forEach { pushMap(toWritableMap(it)) } }

  fun toWritableMap(cam: ProPresetCameraSettings): WritableMap {
    val map = mapFactory()
    cam.cameraId?.let { map.putString("cameraId", it) }
    map.putString("lensFacing", cam.lensFacing)
    cam.zoomRatio?.let { map.putDouble("zoomRatio", it.toDouble()) }
    map.putString("aspectRatio", cam.aspectRatio)
    map.putString("captureFormat", cam.captureFormat)
    map.putBoolean("proPhotoMode", cam.proPhotoMode)
    map.putBoolean("fullResolution", cam.fullResolution)
    map.putString("isoMode", cam.isoMode)
    cam.manualIso?.let { map.putInt("manualIso", it) }
    map.putString("shutterMode", cam.shutterMode)
    cam.manualShutterSpeedNs?.let { map.putDouble("manualShutterSpeedNs", it.toDouble()) }
    map.putString("focusMode", cam.focusMode)
    cam.manualFocusDistanceDiopters?.let {
      map.putDouble("manualFocusDistanceDiopters", it.toDouble())
    }
    map.putString("wbMode", cam.wbMode)
    cam.colorTemperatureKelvin?.let { map.putInt("colorTemperatureKelvin", it) }
    map.putInt("exposureCompensationIndex", cam.exposureCompensationIndex)
    return map
  }

  fun toWritableMap(vid: ProPresetVideoSettings): WritableMap {
    val map = mapFactory()
    map.putString("resolution", vid.resolution)
    map.putInt("fps", vid.fps)
    map.putString("stabilizationMode", vid.stabilizationMode)
    map.putString("codec", vid.codec)
    map.putString("bitrateTier", vid.bitrateTier)
    map.putString("hdrMode", vid.hdrMode)
    map.putString("audioInputId", vid.audioInputId)
    return map
  }

  private fun stringArray(items: List<String>): WritableArray =
      arrayFactory().apply { items.forEach(::pushString) }

  private fun intArray(items: List<Int>): WritableArray =
      arrayFactory().apply { items.forEach(::pushInt) }

  private fun intRangeArray(items: List<IntRangeInfo>): WritableArray =
      arrayFactory().apply { items.forEach { pushMap(toWritableMap(it)) } }

  private fun floatArray(items: List<Float>): WritableArray =
      arrayFactory().apply { items.forEach { pushDouble(it.toDouble()) } }

  private fun doubleArray(items: List<Double>): WritableArray =
      arrayFactory().apply { items.forEach(::pushDouble) }
}
