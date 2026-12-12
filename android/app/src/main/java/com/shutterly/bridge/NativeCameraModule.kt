package com.shutterly.bridge

import android.util.Log
import androidx.lifecycle.LifecycleOwner
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.WritableMap
import com.facebook.react.module.annotations.ReactModule
import com.shutterly.bridge.camera.CameraCapabilityMapper
import com.shutterly.bridge.generated.NativeCameraSpec
import com.shutterly.camera.CameraFlashMode
import com.shutterly.camera.CameraPermissionException
import com.shutterly.camera.CameraSessionEventListener
import com.shutterly.camera.CameraSessionManager
import com.shutterly.camera.CameraStateChangedEvent
import com.shutterly.camera.FocusStateChangedEvent
import com.shutterly.camera.ZoomChangedEvent
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Event sink abstraction allowing JVM unit tests to verify TurboModule event emissions. */
interface CameraBridgeEventSink {
  fun emitCameraStateChanged(payload: WritableMap)

  fun emitFocusStateChanged(payload: WritableMap)

  fun emitZoomChanged(payload: WritableMap)
}

/**
 * Thin TurboModule adapter delegating camera capability inspection, preview lifecycle binding,
 * camera controls, event forwarding, and smoke JPEG capture to [CameraSessionManager].
 */
@ReactModule(name = NativeCameraSpec.NAME)
class NativeCameraModule(
    reactContext: ReactApplicationContext,
    private val sessionManager: CameraSessionManager = CameraSessionManager.getInstance(reactContext),
    private val mapper: CameraCapabilityMapper = CameraCapabilityMapper(),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val eventSink: CameraBridgeEventSink? = null,
) : NativeCameraSpec(reactContext) {

  private val scope = CoroutineScope(SupervisorJob() + dispatcher)
  private var unsubscribeEvents: (() -> Unit)? = null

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
      }

  init {
    unsubscribeEvents = sessionManager.addEventListener(sessionEventListener)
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
  }

  override fun stopPreview(promise: Promise) {
    scope.launch {
      try {
        val status = sessionManager.stopPreview()
        promise.resolve(mapper.toWritableMap(status))
      } catch (t: Throwable) {
        promise.reject(ERROR_PREVIEW_FAILED, "Failed to stop CameraX preview", t)
      }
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

  override fun invalidate() {
    unsubscribeEvents?.invoke()
    unsubscribeEvents = null
    scope.cancel()
    super.invalidate()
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
    const val ERROR_CONTROL_FAILED = "E_CAMERA_CONTROL_FAILED"
    const val ERROR_INVALID_ARGUMENT = "E_CAMERA_INVALID_ARGUMENT"
  }
}
