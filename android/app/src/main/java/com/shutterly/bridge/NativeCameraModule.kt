package com.shutterly.bridge

import android.util.Log
import androidx.lifecycle.LifecycleOwner
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.ReadableType
import com.facebook.react.bridge.WritableMap
import com.facebook.react.module.annotations.ReactModule
import com.shutterly.bridge.camera.CameraCapabilityMapper
import com.shutterly.bridge.generated.NativeCameraSpec
import com.shutterly.camera.AudioInputsSnapshot
import com.shutterly.camera.BurstCaptureEvent
import com.shutterly.camera.BurstCaptureOptions
import com.shutterly.camera.CameraFlashMode
import com.shutterly.camera.CameraPermissionException
import com.shutterly.camera.CameraSessionEventListener
import com.shutterly.camera.CameraSessionManager
import com.shutterly.camera.CameraStateChangedEvent
import com.shutterly.camera.CameraWhiteBalanceMode
import com.shutterly.camera.CapturePhotoOptions
import com.shutterly.camera.DeviceOrientationMonitor
import com.shutterly.camera.DeviceOrientationSample
import com.shutterly.camera.FocusPeakingColor
import com.shutterly.camera.FocusStateChangedEvent
import com.shutterly.camera.HistogramUpdatedEvent
import com.shutterly.camera.ManualLensOptions
import com.shutterly.camera.MonitoringConfigPatch
import com.shutterly.camera.ProControlMode
import com.shutterly.camera.ProControlsPatch
import com.shutterly.camera.ProTelemetryEvent
import com.shutterly.camera.RggbGains
import com.shutterly.camera.ShutterEvent
import com.shutterly.camera.StartVideoRecordingOptions
import com.shutterly.camera.StillCaptureConfigPatch
import com.shutterly.camera.StillCaptureFormat
import com.shutterly.camera.VideoBitrateTier
import com.shutterly.camera.VideoCodec
import com.shutterly.camera.VideoConfigPatch
import com.shutterly.camera.VideoHdrMode
import com.shutterly.camera.VideoRecordingEvent
import com.shutterly.camera.VideoResolutionPreset
import com.shutterly.camera.VideoStabilizationMode
import com.shutterly.camera.ZoomChangedEvent
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import com.shutterly.camera.capabilities.SizeInfo
import com.shutterly.media.CameraPreferencesPatch
import com.shutterly.media.CameraPreferencesRepository
import com.shutterly.media.DataStoreCameraPreferencesRepository
import com.shutterly.media.ProPresetCameraSettings
import com.shutterly.media.ProPresetVideoSettings
import com.shutterly.media.ProPresetsRepository
import com.shutterly.media.ProPresetsStore
import com.shutterly.media.SaveProPresetRequest
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Event sink abstraction allowing JVM unit tests to verify TurboModule event emissions. */
interface CameraBridgeEventSink {
  fun emitCameraStateChanged(payload: WritableMap)

  fun emitFocusStateChanged(payload: WritableMap)

  fun emitZoomChanged(payload: WritableMap)

  fun emitShutter(payload: WritableMap) {}

  fun emitVideoRecordingEvent(payload: WritableMap) {}

  fun emitDeviceOrientationChanged(payload: WritableMap) {}

  fun emitProTelemetryChanged(payload: WritableMap) {}

  fun emitBurstCaptureEvent(payload: WritableMap) {}

  fun emitHistogramUpdated(payload: WritableMap) {}

  fun emitAudioInputsChanged(payload: WritableMap) {}
}

/**
 * Thin TurboModule adapter delegating camera capability inspection, preview lifecycle binding,
 * camera controls, event forwarding, photo capture, and preferences to [CameraSessionManager] and
 * [CameraPreferencesRepository].
 */
@ReactModule(name = NativeCameraSpec.NAME)
class NativeCameraModule(
    reactContext: ReactApplicationContext,
    private val sessionManager: CameraSessionManager = CameraSessionManager.getInstance(reactContext),
    private val mapper: CameraCapabilityMapper = CameraCapabilityMapper(),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val eventSink: CameraBridgeEventSink? = null,
    preferencesRepository: CameraPreferencesRepository? = null,
    proPresetsRepository: ProPresetsRepository? = null,
) : NativeCameraSpec(reactContext) {

  private val preferencesRepositoryDelegate: CameraPreferencesRepository by lazy {
    preferencesRepository ?: DataStoreCameraPreferencesRepository.getInstance(reactApplicationContext)
  }

  private val proPresetsRepositoryDelegate: ProPresetsRepository by lazy {
    proPresetsRepository ?: ProPresetsStore.getInstance(reactApplicationContext)
  }

  private val orientationMonitor: DeviceOrientationMonitor by lazy {
    DeviceOrientationMonitor(reactApplicationContext) { sample ->
      emitDeviceOrientation(sample)
    }
  }

  private val scope = CoroutineScope(SupervisorJob() + dispatcher)
  private var unsubscribeEvents: (() -> Unit)? = null

  /**
   * Start/stop preview requests are enqueued synchronously on the calling thread and drained FIFO
   * by one worker, so a screen-unmount stopPreview cannot dispatch after and cancel the next
   * screen's startPreview on multi-threaded dispatchers.
   */
  private val lifecycleOperations = Channel<suspend () -> Unit>(Channel.UNLIMITED)

  private val sessionEventListener =
      object : CameraSessionEventListener {
        override fun onCameraStateChanged(event: CameraStateChangedEvent) {
          emitSafe("onCameraStateChanged") {
            val payload = mapper.toWritableMap(event)
            if (eventSink != null) {
              eventSink.emitCameraStateChanged(payload)
            } else {
              emitOnCameraStateChanged(payload)
            }
          }
        }

        override fun onFocusStateChanged(event: FocusStateChangedEvent) {
          emitSafe("onFocusStateChanged") {
            val payload = mapper.toWritableMap(event)
            if (eventSink != null) {
              eventSink.emitFocusStateChanged(payload)
            } else {
              emitOnFocusStateChanged(payload)
            }
          }
        }

        override fun onZoomChanged(event: ZoomChangedEvent) {
          emitSafe("onZoomChanged") {
            val payload = mapper.toWritableMap(event)
            if (eventSink != null) {
              eventSink.emitZoomChanged(payload)
            } else {
              emitOnZoomChanged(payload)
            }
          }
        }

        override fun onShutter(event: ShutterEvent) {
          emitSafe("onShutter") {
            val payload = mapper.toWritableMap(event)
            if (eventSink != null) {
              eventSink.emitShutter(payload)
            } else {
              emitOnShutter(payload)
            }
          }
        }

        override fun onVideoRecordingEvent(event: VideoRecordingEvent) {
          emitSafe("onVideoRecordingEvent") {
            val payload = mapper.toWritableMap(event)
            if (eventSink != null) {
              eventSink.emitVideoRecordingEvent(payload)
            } else {
              emitOnVideoRecordingEvent(payload)
            }
          }
        }

        override fun onProTelemetryChanged(event: ProTelemetryEvent) {
          emitSafe("onProTelemetryChanged") {
            val payload = mapper.toWritableMap(event)
            if (eventSink != null) {
              eventSink.emitProTelemetryChanged(payload)
            } else {
              emitOnProTelemetryChanged(payload)
            }
          }
        }

        override fun onBurstCaptureEvent(event: BurstCaptureEvent) {
          emitSafe("onBurstCaptureEvent") {
            val payload = mapper.toWritableMap(event)
            if (eventSink != null) {
              eventSink.emitBurstCaptureEvent(payload)
            } else {
              emitOnBurstCaptureEvent(payload)
            }
          }
        }

        override fun onHistogramUpdated(event: HistogramUpdatedEvent) {
          emitSafe("onHistogramUpdated") {
            val payload = mapper.toWritableMap(event)
            if (eventSink != null) {
              eventSink.emitHistogramUpdated(payload)
            } else {
              emitOnHistogramUpdated(payload)
            }
          }
        }

        override fun onAudioInputsChanged(event: AudioInputsSnapshot) {
          emitSafe("onAudioInputsChanged") {
            val payload = mapper.toWritableMap(event)
            if (eventSink != null) {
              eventSink.emitAudioInputsChanged(payload)
            } else {
              emitOnAudioInputsChanged(payload)
            }
          }
        }
      }

  init {
    unsubscribeEvents = sessionManager.addEventListener(sessionEventListener)
    scope.launch {
      for (operation in lifecycleOperations) {
        try {
          operation()
        } catch (t: Throwable) {
          Log.w(TAG, "Camera lifecycle operation failed", t)
        }
      }
    }
  }

  override fun getCameraCapabilities(promise: Promise) {
    scope.launch {
      try {
        val snapshot = sessionManager.inspectCapabilities()
        logCapabilitySummary(snapshot)
        promise.resolve(mapper.toWritableMap(snapshot))
      } catch (t: Throwable) {
        promise.reject(ERROR_CAPABILITIES_FAILED, "Failed to inspect camera capabilities", t)
      }
    }
  }

  override fun startPreview(cameraId: String?, lensFacing: String?, promise: Promise) {
    val enqueued =
        lifecycleOperations.trySend {
          val lifecycleOwner = reactApplicationContext.currentActivity as? LifecycleOwner
          if (lifecycleOwner == null) {
            promise.reject(
                ERROR_NO_LIFECYCLE,
                "Current activity is unavailable or does not implement LifecycleOwner",
            )
            return@trySend
          }

          try {
            val status =
                sessionManager.startPreview(
                    lifecycleOwner = lifecycleOwner,
                    cameraId = cameraId,
                    lensFacing = lensFacing ?: "BACK",
                )
            promise.resolve(mapper.toWritableMap(status))
          } catch (e: CameraPermissionException) {
            promise.reject(ERROR_PERMISSION_DENIED, e.message, e)
          } catch (t: Throwable) {
            promise.reject(ERROR_PREVIEW_FAILED, "Failed to start CameraX preview", t)
          }
        }
    if (enqueued.isFailure) {
      promise.reject(ERROR_PREVIEW_FAILED, "Camera module is unavailable.")
    }
  }

  override fun stopPreview(promise: Promise) {
    val enqueued =
        lifecycleOperations.trySend {
          try {
            val status = sessionManager.stopPreview()
            promise.resolve(mapper.toWritableMap(status))
          } catch (t: Throwable) {
            promise.reject(ERROR_PREVIEW_FAILED, "Failed to stop CameraX preview", t)
          }
        }
    if (enqueued.isFailure) {
      promise.reject(ERROR_PREVIEW_FAILED, "Camera module is unavailable.")
    }
  }

  override fun captureSmokePhoto(promise: Promise) {
    scope.launch {
      try {
        val result = sessionManager.captureSmokeJpeg()
        promise.resolve(mapper.toWritableMap(result))
      } catch (e: CameraPermissionException) {
        promise.reject(ERROR_PERMISSION_DENIED, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CAPTURE_FAILED, "Failed to capture smoke JPEG", t)
      }
    }
  }

  override fun setZoomRatio(zoomRatio: Double, promise: Promise) {
    if (!zoomRatio.isFinite()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "Zoom ratio must be a finite number.")
      return
    }
    scope.launch {
      try {
        val state = sessionManager.setZoomRatio(zoomRatio.toFloat())
        promise.resolve(mapper.toWritableMap(state))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to set zoom ratio", t)
      }
    }
  }

  override fun setLinearZoom(linearZoom: Double, promise: Promise) {
    if (!linearZoom.isFinite()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "Linear zoom must be a finite number.")
      return
    }
    scope.launch {
      try {
        val state = sessionManager.setLinearZoom(linearZoom.toFloat())
        promise.resolve(mapper.toWritableMap(state))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to set linear zoom", t)
      }
    }
  }

  override fun focusAtPoint(normalizedX: Double, normalizedY: Double, promise: Promise) {
    if (!normalizedX.isFinite() || !normalizedY.isFinite()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "Focus coordinates must be finite numbers.")
      return
    }
    scope.launch {
      try {
        val result =
            sessionManager.focusAtPoint(normalizedX.toFloat(), normalizedY.toFloat())
        promise.resolve(mapper.toWritableMap(result))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to focus at point", t)
      }
    }
  }

  override fun cancelFocusAndMetering(promise: Promise) {
    scope.launch {
      try {
        val result = sessionManager.cancelFocusAndMetering()
        promise.resolve(mapper.toWritableMap(result))
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to cancel focus and metering", t)
      }
    }
  }

  override fun setExposureCompensationIndex(index: Double, promise: Promise) {
    if (!index.isFinite()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "Exposure index must be a finite number.")
      return
    }
    scope.launch {
      try {
        val state = sessionManager.setExposureCompensationIndex(index.roundToInt())
        promise.resolve(mapper.toWritableMap(state))
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to set exposure compensation", t)
      }
    }
  }

  override fun setFlashMode(mode: String, promise: Promise) {
    val parsedMode =
        try {
          CameraFlashMode.fromString(mode)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val state = sessionManager.setFlashMode(parsedMode)
        promise.resolve(mapper.toWritableMap(state))
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to set flash mode", t)
      }
    }
  }

  override fun setAspectRatio(aspectRatio: String, promise: Promise) {
    val normalized = normalizeSupportedAspectRatio(aspectRatio)
    if (normalized == null) {
      promise.reject(
          ERROR_INVALID_ARGUMENT,
          "Unsupported aspect ratio '$aspectRatio'. Expected one of: 4:3, 16:9, 1:1, full.",
      )
      return
    }
    scope.launch {
      try {
        val status = sessionManager.setAspectRatio(normalized)
        promise.resolve(mapper.toWritableMap(status))
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to set aspect ratio", t)
      }
    }
  }

  override fun capturePhoto(options: ReadableMap, promise: Promise) {
    val parsedOptions =
        try {
          parseCaptureOptions(options)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val result = sessionManager.capturePhoto(parsedOptions)
        promise.resolve(mapper.toWritableMap(result))
      } catch (e: CameraPermissionException) {
        promise.reject(ERROR_PERMISSION_DENIED, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CAPTURE_FAILED, "Failed to capture photo", t)
      }
    }
  }

  override fun startRecording(options: ReadableMap, promise: Promise) {
    val parsedOptions =
        try {
          parseStartVideoOptions(options)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val status = sessionManager.startRecording(parsedOptions)
        promise.resolve(mapper.toWritableMap(status))
      } catch (e: CameraPermissionException) {
        promise.reject(ERROR_PERMISSION_DENIED, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_RECORDING_FAILED, "Failed to start video recording", t)
      }
    }
  }

  override fun pauseRecording(promise: Promise) {
    scope.launch {
      try {
        val status = sessionManager.pauseRecording()
        promise.resolve(mapper.toWritableMap(status))
      } catch (t: Throwable) {
        promise.reject(ERROR_RECORDING_FAILED, "Failed to pause video recording", t)
      }
    }
  }

  override fun resumeRecording(promise: Promise) {
    scope.launch {
      try {
        val status = sessionManager.resumeRecording()
        promise.resolve(mapper.toWritableMap(status))
      } catch (t: Throwable) {
        promise.reject(ERROR_RECORDING_FAILED, "Failed to resume video recording", t)
      }
    }
  }

  override fun stopRecording(promise: Promise) {
    scope.launch {
      try {
        val result = sessionManager.stopRecording()
        promise.resolve(mapper.toWritableMap(result))
      } catch (t: Throwable) {
        promise.reject(ERROR_RECORDING_FAILED, "Failed to stop video recording", t)
      }
    }
  }

  override fun getRecordingStatus(promise: Promise) {
    scope.launch {
      try {
        val status = sessionManager.getRecordingStatus()
        promise.resolve(mapper.toWritableMap(status))
      } catch (t: Throwable) {
        promise.reject(ERROR_RECORDING_FAILED, "Failed to get video recording status", t)
      }
    }
  }

  override fun getCameraPreferences(promise: Promise) {
    scope.launch {
      try {
        val prefs = preferencesRepositoryDelegate.getPreferences()
        promise.resolve(mapper.toWritableMap(prefs))
      } catch (t: Throwable) {
        promise.reject(ERROR_PREFERENCES_FAILED, "Failed to read camera preferences", t)
      }
    }
  }

  override fun updateCameraPreferences(patch: ReadableMap, promise: Promise) {
    val parsedPatch =
        try {
          parsePreferencesPatch(patch)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val updated = preferencesRepositoryDelegate.updatePreferences(parsedPatch)
        promise.resolve(mapper.toWritableMap(updated))
      } catch (t: Throwable) {
        promise.reject(ERROR_PREFERENCES_FAILED, "Failed to update camera preferences", t)
      }
    }
  }

  override fun startOrientationUpdates(promise: Promise) {
    try {
      promise.resolve(orientationMonitor.start())
    } catch (t: Throwable) {
      promise.reject(ERROR_CONTROL_FAILED, "Failed to start device orientation updates", t)
    }
  }

  override fun stopOrientationUpdates(promise: Promise) {
    try {
      orientationMonitor.stop()
      promise.resolve(null)
    } catch (t: Throwable) {
      promise.reject(ERROR_CONTROL_FAILED, "Failed to stop device orientation updates", t)
    }
  }

  override fun getProControlState(promise: Promise) {
    try {
      promise.resolve(mapper.toWritableMap(sessionManager.getProControlState()))
    } catch (t: Throwable) {
      promise.reject(ERROR_CONTROL_FAILED, "Failed to read Pro control state", t)
    }
  }

  override fun setProControls(patch: ReadableMap, promise: Promise) {
    val parsedPatch =
        try {
          parseProControlsPatch(patch)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val state = sessionManager.setProControls(parsedPatch)
        promise.resolve(mapper.toWritableMap(state))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to update Pro controls", t)
      }
    }
  }

  override fun resetProControls(promise: Promise) {
    scope.launch {
      try {
        val state = sessionManager.resetProControls()
        promise.resolve(mapper.toWritableMap(state))
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to reset Pro controls", t)
      }
    }
  }

  override fun selectManualLens(options: ReadableMap, promise: Promise) {
    val parsedOptions =
        try {
          parseManualLensOptions(options)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      val lifecycleOwner = reactApplicationContext.currentActivity as? LifecycleOwner
      if (lifecycleOwner == null) {
        promise.reject(
            ERROR_NO_LIFECYCLE,
            "Current activity is unavailable or does not implement LifecycleOwner",
        )
        return@launch
      }
      try {
        val status = sessionManager.selectManualLens(lifecycleOwner, parsedOptions)
        promise.resolve(mapper.toWritableMap(status))
      } catch (e: CameraPermissionException) {
        promise.reject(ERROR_PERMISSION_DENIED, e.message, e)
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_PREVIEW_FAILED, "Failed to select manual lens", t)
      }
    }
  }

  override fun getStillCaptureConfig(promise: Promise) {
    try {
      promise.resolve(mapper.toWritableMap(sessionManager.getStillCaptureConfig()))
    } catch (t: Throwable) {
      promise.reject(ERROR_CONTROL_FAILED, "Failed to read still capture configuration", t)
    }
  }

  override fun setStillCaptureConfig(patch: ReadableMap, promise: Promise) {
    val parsedPatch =
        try {
          parseStillCaptureConfigPatch(patch)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val config = sessionManager.setStillCaptureConfig(parsedPatch)
        promise.resolve(mapper.toWritableMap(config))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to update still capture configuration", t)
      }
    }
  }

  override fun startBurstCapture(options: ReadableMap, promise: Promise) {
    val parsedOptions =
        try {
          parseBurstCaptureOptions(options)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val status = sessionManager.startBurstCapture(parsedOptions)
        promise.resolve(mapper.toWritableMap(status))
      } catch (e: CameraPermissionException) {
        promise.reject(ERROR_PERMISSION_DENIED, e.message, e)
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CAPTURE_FAILED, "Failed to start burst capture", t)
      }
    }
  }

  override fun stopBurstCapture(promise: Promise) {
    scope.launch {
      try {
        val result = sessionManager.stopBurstCapture()
        promise.resolve(mapper.toWritableMap(result))
      } catch (t: Throwable) {
        promise.reject(ERROR_CAPTURE_FAILED, "Failed to stop burst capture", t)
      }
    }
  }

  override fun getBurstCaptureStatus(promise: Promise) {
    try {
      promise.resolve(mapper.toWritableMap(sessionManager.getBurstCaptureStatus()))
    } catch (t: Throwable) {
      promise.reject(ERROR_CAPTURE_FAILED, "Failed to read burst capture status", t)
    }
  }

  override fun getMonitoringConfig(promise: Promise) {
    try {
      promise.resolve(mapper.toWritableMap(sessionManager.getMonitoringConfig()))
    } catch (t: Throwable) {
      promise.reject(ERROR_CONTROL_FAILED, "Failed to read monitoring configuration", t)
    }
  }

  override fun setMonitoringConfig(patch: ReadableMap, promise: Promise) {
    val parsedPatch =
        try {
          parseMonitoringConfigPatch(patch)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val status = sessionManager.setMonitoringConfig(parsedPatch)
        promise.resolve(mapper.toWritableMap(status))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to update monitoring configuration", t)
      }
    }
  }

  override fun resetMonitoringConfig(promise: Promise) {
    scope.launch {
      try {
        val status = sessionManager.resetMonitoringConfig()
        promise.resolve(mapper.toWritableMap(status))
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to reset monitoring configuration", t)
      }
    }
  }

  override fun getVideoConfig(promise: Promise) {
    try {
      promise.resolve(mapper.toWritableMap(sessionManager.getVideoConfig()))
    } catch (t: Throwable) {
      promise.reject(ERROR_CONTROL_FAILED, "Failed to read video configuration", t)
    }
  }

  override fun setVideoConfig(patch: ReadableMap, promise: Promise) {
    val parsedPatch =
        try {
          parseVideoConfigPatch(patch)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val config = sessionManager.setVideoConfig(parsedPatch)
        promise.resolve(mapper.toWritableMap(config))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to update video configuration", t)
      }
    }
  }

  override fun resetVideoConfig(promise: Promise) {
    scope.launch {
      try {
        val config = sessionManager.resetVideoConfig()
        promise.resolve(mapper.toWritableMap(config))
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to reset video configuration", t)
      }
    }
  }

  override fun getAudioInputs(promise: Promise) {
    try {
      promise.resolve(mapper.toWritableMap(sessionManager.getAudioInputs()))
    } catch (t: Throwable) {
      promise.reject(ERROR_CONTROL_FAILED, "Failed to enumerate audio input devices", t)
    }
  }

  override fun setPreferredAudioInput(inputId: String, promise: Promise) {
    val trimmed = inputId.trim()
    if (trimmed.isEmpty()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "inputId must not be blank.")
      return
    }
    try {
      val snapshot = sessionManager.setPreferredAudioInput(trimmed)
      promise.resolve(mapper.toWritableMap(snapshot))
    } catch (t: Throwable) {
      promise.reject(ERROR_CONTROL_FAILED, "Failed to set preferred audio input", t)
    }
  }

  override fun getProPresets(promise: Promise) {
    scope.launch {
      try {
        val presets = proPresetsRepositoryDelegate.listPresets()
        promise.resolve(mapper.toWritableArray(presets))
      } catch (t: Throwable) {
        promise.reject(ERROR_PREFERENCES_FAILED, "Failed to read Pro presets", t)
      }
    }
  }

  override fun saveProPreset(request: ReadableMap, promise: Promise) {
    val parsed =
        try {
          parseSaveProPresetRequest(request)
        } catch (e: IllegalArgumentException) {
          promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
          return
        }
    scope.launch {
      try {
        val saved = proPresetsRepositoryDelegate.savePreset(parsed)
        promise.resolve(mapper.toWritableMap(saved))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_PREFERENCES_FAILED, "Failed to save Pro preset", t)
      }
    }
  }

  override fun saveCurrentAsProPreset(name: String, promise: Promise) {
    val trimmedName = name.trim()
    if (trimmedName.isEmpty()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "Preset name must not be blank.")
      return
    }
    scope.launch {
      try {
        val (cameraSettings, videoSettings) = sessionManager.capturePresetSnapshot()
        val saved =
            proPresetsRepositoryDelegate.savePreset(
                SaveProPresetRequest(
                    name = trimmedName,
                    cameraSettings = cameraSettings,
                    videoSettings = videoSettings,
                ),
            )
        promise.resolve(mapper.toWritableMap(saved))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_PREFERENCES_FAILED, "Failed to save current Pro preset", t)
      }
    }
  }

  override fun applyProPreset(presetId: String, promise: Promise) {
    val trimmedId = presetId.trim()
    if (trimmedId.isEmpty()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "presetId must not be blank.")
      return
    }
    scope.launch {
      try {
        val preset =
            proPresetsRepositoryDelegate.getPreset(trimmedId)
                ?: throw NoSuchElementException("Preset '$trimmedId' was not found.")
        val lifecycleOwner = reactApplicationContext.currentActivity as? LifecycleOwner
        sessionManager.applyShootingPreset(
            lifecycleOwner = lifecycleOwner,
            cameraSettings = preset.cameraSettings,
            videoSettings = preset.videoSettings,
        )
        val resultMap = Arguments.createMap()
        resultMap.putMap("preset", mapper.toWritableMap(preset))
        resultMap.putMap("proControls", mapper.toWritableMap(sessionManager.getProControlState()))
        resultMap.putMap("stillConfig", mapper.toWritableMap(sessionManager.getStillCaptureConfig()))
        resultMap.putMap("videoConfig", mapper.toWritableMap(sessionManager.getVideoConfig()))
        promise.resolve(resultMap)
      } catch (e: NoSuchElementException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (e: CameraPermissionException) {
        promise.reject(ERROR_PERMISSION_DENIED, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_CONTROL_FAILED, "Failed to apply Pro preset", t)
      }
    }
  }

  override fun renameProPreset(presetId: String, newName: String, promise: Promise) {
    val trimmedId = presetId.trim()
    val trimmedName = newName.trim()
    if (trimmedId.isEmpty() || trimmedName.isEmpty()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "presetId and newName must not be blank.")
      return
    }
    scope.launch {
      try {
        val renamed = proPresetsRepositoryDelegate.renamePreset(trimmedId, trimmedName)
        promise.resolve(mapper.toWritableMap(renamed))
      } catch (e: IllegalArgumentException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (e: NoSuchElementException) {
        promise.reject(ERROR_INVALID_ARGUMENT, e.message, e)
      } catch (t: Throwable) {
        promise.reject(ERROR_PREFERENCES_FAILED, "Failed to rename Pro preset", t)
      }
    }
  }

  override fun deleteProPreset(presetId: String, promise: Promise) {
    val trimmedId = presetId.trim()
    if (trimmedId.isEmpty()) {
      promise.reject(ERROR_INVALID_ARGUMENT, "presetId must not be blank.")
      return
    }
    scope.launch {
      try {
        val deleted = proPresetsRepositoryDelegate.deletePreset(trimmedId)
        promise.resolve(deleted)
      } catch (t: Throwable) {
        promise.reject(ERROR_PREFERENCES_FAILED, "Failed to delete Pro preset", t)
      }
    }
  }

  private fun parseCaptureOptions(options: ReadableMap): CapturePhotoOptions {
    val aspectRatio =
        readOptionalString(options, "aspectRatio")?.let { raw ->
          normalizeSupportedAspectRatio(raw)
              ?: throw IllegalArgumentException(
                  "Unsupported aspect ratio '$raw'. Expected one of: 4:3, 16:9, 1:1, full.",
              )
        }
    val flashMode = readOptionalString(options, "flashMode")?.let(CameraFlashMode::fromString)
    val rotationDegrees =
        readOptionalNumber(options, "rotationDegrees")?.let { raw ->
          require(raw.isFinite()) { "rotationDegrees must be a finite number." }
          raw.roundToInt()
        }
    val format = readOptionalString(options, "format")?.let(StillCaptureFormat::fromString)
    val targetResolution = readOptionalMap(options, "targetResolution")?.let(::parseSizeInfo)
    return CapturePhotoOptions(
        aspectRatio = aspectRatio,
        flashMode = flashMode,
        rotationDegrees = rotationDegrees,
        format = format,
        targetResolution = targetResolution,
    )
  }

  private fun parseStillCaptureConfigPatch(patch: ReadableMap): StillCaptureConfigPatch {
    val format = readOptionalString(patch, "format")?.let(StillCaptureFormat::fromString)
    val proPhotoMode = readOptionalBoolean(patch, "proPhotoMode")
    val fullResolution = readOptionalBoolean(patch, "fullResolution")
    val targetResolution = readOptionalMap(patch, "targetResolution")?.let(::parseSizeInfo)
    val clearTargetResolution = readOptionalBoolean(patch, "clearTargetResolution") ?: false
    val aspectRatio =
        readOptionalString(patch, "aspectRatio")?.let { raw ->
          normalizeSupportedAspectRatio(raw)
              ?: throw IllegalArgumentException(
                  "Unsupported aspect ratio '$raw'. Expected one of: 4:3, 16:9, 1:1, full.",
              )
        }
    return StillCaptureConfigPatch(
        format = format,
        proPhotoMode = proPhotoMode,
        fullResolution = fullResolution,
        targetResolution = targetResolution,
        clearTargetResolution = clearTargetResolution,
        aspectRatio = aspectRatio,
    )
  }

  private fun parseBurstCaptureOptions(options: ReadableMap): BurstCaptureOptions {
    val aspectRatio =
        readOptionalString(options, "aspectRatio")?.let { raw ->
          normalizeSupportedAspectRatio(raw)
              ?: throw IllegalArgumentException(
                  "Unsupported aspect ratio '$raw'. Expected one of: 4:3, 16:9, 1:1, full.",
              )
        }
    val flashMode = readOptionalString(options, "flashMode")?.let(CameraFlashMode::fromString)
    val rotationDegrees =
        readOptionalNumber(options, "rotationDegrees")?.let { raw ->
          require(raw.isFinite()) { "rotationDegrees must be a finite number." }
          raw.roundToInt()
        }
    val maxFrames =
        readOptionalNumber(options, "maxFrames")?.let { raw ->
          require(raw.isFinite() && raw >= 1.0) { "maxFrames must be at least 1." }
          raw.roundToInt()
        } ?: BurstCaptureOptions.DEFAULT_MAX_FRAMES
    val format = readOptionalString(options, "format")?.let(StillCaptureFormat::fromString)
    val targetResolution = readOptionalMap(options, "targetResolution")?.let(::parseSizeInfo)
    return BurstCaptureOptions(
        aspectRatio = aspectRatio,
        flashMode = flashMode,
        rotationDegrees = rotationDegrees,
        maxFrames = maxFrames,
        format = format,
        targetResolution = targetResolution,
    )
  }

  private fun parseSizeInfo(map: ReadableMap): SizeInfo {
    val width =
        readOptionalNumber(map, "width")?.let { raw ->
          require(raw.isFinite() && raw > 0.0) { "targetResolution.width must be positive." }
          raw.roundToInt()
        } ?: throw IllegalArgumentException("targetResolution.width is required.")
    val height =
        readOptionalNumber(map, "height")?.let { raw ->
          require(raw.isFinite() && raw > 0.0) { "targetResolution.height must be positive." }
          raw.roundToInt()
        } ?: throw IllegalArgumentException("targetResolution.height is required.")
    val mp =
        readOptionalNumber(map, "megapixels")
            ?: (((width.toDouble() * height.toDouble()) / 1_000_000.0 * 100.0).roundToInt() / 100.0)
    return SizeInfo(width = width, height = height, megapixels = mp)
  }

  private fun parseStartVideoOptions(options: ReadableMap): StartVideoRecordingOptions {
    val enableAudio = readOptionalBoolean(options, "enableAudio") ?: true
    val rotationDegrees =
        readOptionalNumber(options, "rotationDegrees")?.let { raw ->
          require(raw.isFinite()) { "rotationDegrees must be a finite number." }
          raw.roundToInt()
        }
    val audioInputId = readOptionalString(options, "audioInputId")
    return StartVideoRecordingOptions(
        enableAudio = enableAudio,
        rotationDegrees = rotationDegrees,
        audioInputId = audioInputId,
    )
  }

  private fun parseVideoConfigPatch(patch: ReadableMap): VideoConfigPatch {
    val resolution = readOptionalString(patch, "resolution")?.let(VideoResolutionPreset::fromString)
    val fps =
        readOptionalNumber(patch, "fps")?.let { raw ->
          require(raw.isFinite()) { "fps must be a finite number." }
          raw.roundToInt()
        }
    val stabilizationMode =
        readOptionalString(patch, "stabilizationMode")?.let(VideoStabilizationMode::fromString)
    val codec = readOptionalString(patch, "codec")?.let(VideoCodec::fromString)
    val bitrateTier = readOptionalString(patch, "bitrateTier")?.let(VideoBitrateTier::fromString)
    val hdrMode = readOptionalString(patch, "hdrMode")?.let(VideoHdrMode::fromString)
    val audioInputId = readOptionalString(patch, "audioInputId")
    return VideoConfigPatch(
        resolution = resolution,
        fps = fps,
        stabilizationMode = stabilizationMode,
        codec = codec,
        bitrateTier = bitrateTier,
        hdrMode = hdrMode,
        audioInputId = audioInputId,
    )
  }

  private fun parseSaveProPresetRequest(map: ReadableMap): SaveProPresetRequest {
    val id = readOptionalString(map, "id")
    val name =
        readOptionalString(map, "name")?.trim()?.takeIf(String::isNotEmpty)
            ?: throw IllegalArgumentException("Preset name is required.")
    val camMap = readOptionalMap(map, "cameraSettings")
    val vidMap = readOptionalMap(map, "videoSettings")
    val cameraSettings =
        if (camMap != null) {
          ProPresetCameraSettings(
              cameraId = readOptionalString(camMap, "cameraId"),
              lensFacing = readOptionalString(camMap, "lensFacing") ?: "BACK",
              zoomRatio = readOptionalNumber(camMap, "zoomRatio")?.toFloat(),
              aspectRatio = readOptionalString(camMap, "aspectRatio") ?: "4:3",
              captureFormat = readOptionalString(camMap, "captureFormat") ?: "JPEG",
              proPhotoMode = readOptionalBoolean(camMap, "proPhotoMode") ?: false,
              fullResolution = readOptionalBoolean(camMap, "fullResolution") ?: false,
              isoMode = readOptionalString(camMap, "isoMode") ?: "AUTO",
              manualIso = readOptionalNumber(camMap, "manualIso")?.roundToInt(),
              shutterMode = readOptionalString(camMap, "shutterMode") ?: "AUTO",
              manualShutterSpeedNs = readOptionalNumber(camMap, "manualShutterSpeedNs")?.let(Math::round),
              focusMode = readOptionalString(camMap, "focusMode") ?: "AUTO",
              manualFocusDistanceDiopters =
                  readOptionalNumber(camMap, "manualFocusDistanceDiopters")?.toFloat(),
              wbMode = readOptionalString(camMap, "wbMode") ?: "AUTO",
              colorTemperatureKelvin =
                  readOptionalNumber(camMap, "colorTemperatureKelvin")?.roundToInt(),
              exposureCompensationIndex =
                  readOptionalNumber(camMap, "exposureCompensationIndex")?.roundToInt() ?: 0,
          )
        } else {
          ProPresetCameraSettings()
        }
    val videoSettings =
        if (vidMap != null) {
          ProPresetVideoSettings(
              resolution = readOptionalString(vidMap, "resolution") ?: "4K",
              fps = readOptionalNumber(vidMap, "fps")?.roundToInt() ?: 30,
              stabilizationMode = readOptionalString(vidMap, "stabilizationMode") ?: "EIS",
              codec = readOptionalString(vidMap, "codec") ?: "H264",
              bitrateTier = readOptionalString(vidMap, "bitrateTier") ?: "STANDARD",
              hdrMode = readOptionalString(vidMap, "hdrMode") ?: "SDR",
              audioInputId = readOptionalString(vidMap, "audioInputId") ?: "auto",
          )
        } else {
          ProPresetVideoSettings()
        }
    return SaveProPresetRequest(
        id = id,
        name = name,
        cameraSettings = cameraSettings,
        videoSettings = videoSettings,
    )
  }

  private fun parsePreferencesPatch(patch: ReadableMap): CameraPreferencesPatch {
    val activeCameraId = readOptionalString(patch, "activeCameraId")
    val clearActiveCameraId = readOptionalBoolean(patch, "clearActiveCameraId") ?: false
    val lensFacing =
        readOptionalString(patch, "lensFacing")?.also { raw ->
          val upper = raw.trim().uppercase()
          require(upper == "BACK" || upper == "FRONT") {
            "Unsupported lensFacing '$raw'. Expected BACK or FRONT."
          }
        }
    val aspectRatio =
        readOptionalString(patch, "aspectRatio")?.let { raw ->
          normalizeSupportedAspectRatio(raw)
              ?: throw IllegalArgumentException(
                  "Unsupported aspect ratio '$raw'. Expected one of: 4:3, 16:9, 1:1, full.",
              )
        }
    val timerSeconds =
        readOptionalNumber(patch, "timerSeconds")?.let { raw ->
          require(raw.isFinite()) { "timerSeconds must be a finite number." }
          val rounded = raw.roundToInt()
          require(rounded == 0 || rounded == 3 || rounded == 10) {
            "Unsupported timerSeconds '$rounded'. Expected 0, 3, or 10."
          }
          rounded
        }
    val flashMode =
        readOptionalString(patch, "flashMode")?.let { CameraFlashMode.fromString(it).name }
    val gridEnabled = readOptionalBoolean(patch, "gridEnabled")
    val levelEnabled = readOptionalBoolean(patch, "levelEnabled")

    return CameraPreferencesPatch(
        activeCameraId = activeCameraId,
        clearActiveCameraId = clearActiveCameraId,
        lensFacing = lensFacing,
        aspectRatio = aspectRatio,
        timerSeconds = timerSeconds,
        flashMode = flashMode,
        gridEnabled = gridEnabled,
        levelEnabled = levelEnabled,
    )
  }

  private fun parseProControlsPatch(patch: ReadableMap): ProControlsPatch {
    val isoMode = readOptionalString(patch, "isoMode")?.let(ProControlMode::fromString)
    val manualIso =
        readOptionalNumber(patch, "manualIso")?.let { raw ->
          require(raw.isFinite() && raw > 0.0) { "manualIso must be a positive finite number." }
          raw.roundToInt()
        }
    val shutterMode = readOptionalString(patch, "shutterMode")?.let(ProControlMode::fromString)
    val manualShutterSpeedNs =
        readOptionalNumber(patch, "manualShutterSpeedNs")?.let { raw ->
          require(raw.isFinite() && raw > 0.0) {
            "manualShutterSpeedNs must be a positive finite number."
          }
          Math.round(raw)
        }
    val focusMode = readOptionalString(patch, "focusMode")?.let(ProControlMode::fromString)
    val manualFocusDistanceDiopters =
        readOptionalNumber(patch, "manualFocusDistanceDiopters")?.let { raw ->
          require(raw.isFinite() && raw >= 0.0) {
            "manualFocusDistanceDiopters must be a non-negative finite number."
          }
          raw.toFloat()
        }
    val wbMode = readOptionalString(patch, "wbMode")?.let(CameraWhiteBalanceMode::fromString)
    val colorTemperatureKelvin =
        readOptionalNumber(patch, "colorTemperatureKelvin")?.let { raw ->
          require(raw.isFinite() && raw > 0.0) {
            "colorTemperatureKelvin must be a positive finite number."
          }
          raw.roundToInt()
        }
    val rggbGains = readOptionalMap(patch, "rggbGains")?.let(::parseRggbGains)
    val afLocked = readOptionalBoolean(patch, "afLocked")
    val aeLocked = readOptionalBoolean(patch, "aeLocked")

    return ProControlsPatch(
        isoMode = isoMode,
        manualIso = manualIso,
        shutterMode = shutterMode,
        manualShutterSpeedNs = manualShutterSpeedNs,
        focusMode = focusMode,
        manualFocusDistanceDiopters = manualFocusDistanceDiopters,
        wbMode = wbMode,
        colorTemperatureKelvin = colorTemperatureKelvin,
        rggbGains = rggbGains,
        afLocked = afLocked,
        aeLocked = aeLocked,
    )
  }

  private fun parseRggbGains(map: ReadableMap): RggbGains {
    val red = readRequiredFiniteFloat(map, "red")
    val greenEven = readRequiredFiniteFloat(map, "greenEven")
    val greenOdd = readRequiredFiniteFloat(map, "greenOdd")
    val blue = readRequiredFiniteFloat(map, "blue")
    return RggbGains(red = red, greenEven = greenEven, greenOdd = greenOdd, blue = blue)
  }

  private fun parseManualLensOptions(options: ReadableMap): ManualLensOptions {
    val cameraId =
        readOptionalString(options, "cameraId")?.trim()?.takeIf(String::isNotEmpty)
            ?: throw IllegalArgumentException("cameraId is required.")
    val zoomRatio =
        readOptionalNumber(options, "zoomRatio")?.let { raw ->
          require(raw.isFinite() && raw > 0.0) { "zoomRatio must be a positive finite number." }
          raw.toFloat()
        }
    return ManualLensOptions(cameraId = cameraId, zoomRatio = zoomRatio)
  }

  private fun parseMonitoringConfigPatch(patch: ReadableMap): MonitoringConfigPatch {
    val histogramEnabled = readOptionalBoolean(patch, "histogramEnabled")
    val rgbHistogramEnabled = readOptionalBoolean(patch, "rgbHistogramEnabled")
    val focusPeakingEnabled = readOptionalBoolean(patch, "focusPeakingEnabled")
    val focusPeakingColor =
        readOptionalString(patch, "focusPeakingColor")?.let(FocusPeakingColor::fromString)
    val focusPeakingSensitivity =
        readOptionalNumber(patch, "focusPeakingSensitivity")?.let { raw ->
          require(raw.isFinite()) { "focusPeakingSensitivity must be a finite number." }
          raw.toFloat()
        }
    val zebraEnabled = readOptionalBoolean(patch, "zebraEnabled")
    val zebraThreshold =
        readOptionalNumber(patch, "zebraThreshold")?.let { raw ->
          require(raw.isFinite()) { "zebraThreshold must be a finite number." }
          raw.toFloat()
        }
    return MonitoringConfigPatch(
        histogramEnabled = histogramEnabled,
        rgbHistogramEnabled = rgbHistogramEnabled,
        focusPeakingEnabled = focusPeakingEnabled,
        focusPeakingColor = focusPeakingColor,
        focusPeakingSensitivity = focusPeakingSensitivity,
        zebraEnabled = zebraEnabled,
        zebraThreshold = zebraThreshold,
    )
  }

  private fun readRequiredFiniteFloat(map: ReadableMap, key: String): Float {
    val value =
        readOptionalNumber(map, key)
            ?: throw IllegalArgumentException("Expected finite number for '$key'.")
    require(value.isFinite() && value > 0.0) { "'$key' must be a positive finite number." }
    return value.toFloat()
  }

  private fun readOptionalMap(map: ReadableMap, key: String): ReadableMap? {
    if (!map.hasKey(key) || map.isNull(key)) return null
    if (map.getType(key) != ReadableType.Map) {
      throw IllegalArgumentException("Expected object map for '$key'.")
    }
    return map.getMap(key)
  }

  private fun readOptionalString(map: ReadableMap, key: String): String? {
    if (!map.hasKey(key) || map.isNull(key)) return null
    if (map.getType(key) != ReadableType.String) {
      throw IllegalArgumentException("Expected string for '$key'.")
    }
    return map.getString(key)
  }

  private fun readOptionalNumber(map: ReadableMap, key: String): Double? {
    if (!map.hasKey(key) || map.isNull(key)) return null
    if (map.getType(key) != ReadableType.Number) {
      throw IllegalArgumentException("Expected number for '$key'.")
    }
    return map.getDouble(key)
  }

  private fun readOptionalBoolean(map: ReadableMap, key: String): Boolean? {
    if (!map.hasKey(key) || map.isNull(key)) return null
    if (map.getType(key) != ReadableType.Boolean) {
      throw IllegalArgumentException("Expected boolean for '$key'.")
    }
    return map.getBoolean(key)
  }

  private fun normalizeSupportedAspectRatio(raw: String?): String? =
      when (raw?.trim()?.lowercase()) {
        CameraSessionManager.ASPECT_RATIO_4_3 -> CameraSessionManager.ASPECT_RATIO_4_3
        CameraSessionManager.ASPECT_RATIO_16_9 -> CameraSessionManager.ASPECT_RATIO_16_9
        CameraSessionManager.ASPECT_RATIO_1_1 -> CameraSessionManager.ASPECT_RATIO_1_1
        CameraSessionManager.ASPECT_RATIO_FULL -> CameraSessionManager.ASPECT_RATIO_FULL
        else -> null
      }

  override fun invalidate() {
    runCatching { orientationMonitor.stop() }
    unsubscribeEvents?.invoke()
    unsubscribeEvents = null
    lifecycleOperations.close()
    scope.cancel()
    super.invalidate()
  }

  private fun emitDeviceOrientation(sample: DeviceOrientationSample) {
    emitSafe("onDeviceOrientationChanged") {
      val payload = mapper.toWritableMap(sample)
      if (eventSink != null) {
        eventSink.emitDeviceOrientationChanged(payload)
      } else {
        emitOnDeviceOrientationChanged(payload)
      }
    }
  }

  private inline fun emitSafe(eventName: String, emit: () -> Unit) {
    try {
      emit()
    } catch (t: Throwable) {
      Log.w(TAG, "Failed to emit $eventName event", t)
    }
  }

  private fun logCapabilitySummary(snapshot: CameraCapabilityMatrixSnapshot) {
    Log.i(
        TAG,
        "CapabilityMatrix device=${snapshot.deviceManufacturer} ${snapshot.deviceModel} sdk=${snapshot.sdkInt} " +
            "listed=${snapshot.logicalCameraIdCount} total=${snapshot.totalEnumeratedCameraCount} " +
            "cameraX=${snapshot.cameraXAvailable} extensions=${snapshot.cameraXExtensionsAvailable}",
    )
    snapshot.cameras.forEach { cam ->
      val extSummary =
          cam.cameraXExtensions.joinToString(",") { "${it.mode}=${it.supported}" }.ifEmpty { "none" }
      val streamSummary =
          cam.streamCapabilities.joinToString("; ") { s ->
            val max = s.maxResolution?.let { "${it.width}x${it.height}(${it.megapixels}MP)" } ?: "none"
            "${s.formatName}:${s.outputCount}:max=$max"
          }
      val maxResSummary =
          cam.maxResolutionStreamCapabilities.joinToString("; ") { s ->
            val max = s.maxResolution?.let { "${it.width}x${it.height}(${it.megapixels}MP)" } ?: "none"
            "${s.formatName}:${s.outputCount}:max=$max"
          }
      Log.i(
          TAG,
          "Camera[${cam.cameraId}] facing=${cam.lensFacing} hw=${cam.hardwareLevel} " +
              "listed=${cam.listedInCameraIdList} physicalOnly=${cam.isPhysicalOnly} " +
              "parents=${cam.parentLogicalIds} subIds=${cam.physicalCameraIds} " +
              "focal=${cam.focalLengthsMm} f=${cam.aperturesFNumber} " +
              "raw=${cam.supportsRaw} manualSensor=${cam.supportsManualSensor} " +
              "iso=${cam.manualSensor.isoRange} expNs=${cam.manualSensor.exposureTimeRangeNs} " +
              "focusCal=${cam.manualSensor.focusDistanceCalibration} minFocus=${cam.manualSensor.minimumFocusDistanceDiopters} " +
              "zoom=${cam.manualSensor.zoomRatioRange} ext=[$extSummary] " +
              "caps=${cam.capabilities} streams=[$streamSummary] maxResStreams=[$maxResSummary]",
      )
    }
  }

  companion object {
    private const val TAG = "ShutterlyCameraDiag"
    const val ERROR_CAPABILITIES_FAILED = "E_CAMERA_CAPABILITIES_FAILED"
    const val ERROR_NO_LIFECYCLE = "E_NO_ACTIVITY_LIFECYCLE"
    const val ERROR_PERMISSION_DENIED = "E_CAMERA_PERMISSION_DENIED"
    const val ERROR_PREVIEW_FAILED = "E_CAMERA_PREVIEW_FAILED"
    const val ERROR_CAPTURE_FAILED = "E_CAMERA_CAPTURE_FAILED"
    const val ERROR_RECORDING_FAILED = "E_CAMERA_RECORDING_FAILED"
    const val ERROR_CONTROL_FAILED = "E_CAMERA_CONTROL_FAILED"
    const val ERROR_INVALID_ARGUMENT = "E_CAMERA_INVALID_ARGUMENT"
    const val ERROR_PREFERENCES_FAILED = "E_CAMERA_PREFERENCES_FAILED"
  }
}
