package com.shutterly.bridge

import android.util.Log
import androidx.lifecycle.LifecycleOwner
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.module.annotations.ReactModule
import com.shutterly.bridge.camera.CameraCapabilityMapper
import com.shutterly.bridge.generated.NativeCameraSpec
import com.shutterly.camera.CameraPermissionException
import com.shutterly.camera.CameraSessionManager
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Thin TurboModule adapter delegating camera capability inspection, preview lifecycle binding, and
 * smoke JPEG capture to [CameraSessionManager].
 */
@ReactModule(name = NativeCameraSpec.NAME)
class NativeCameraModule(
    reactContext: ReactApplicationContext,
    private val sessionManager: CameraSessionManager = CameraSessionManager.getInstance(reactContext),
    private val mapper: CameraCapabilityMapper = CameraCapabilityMapper(),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : NativeCameraSpec(reactContext) {

  private val scope = CoroutineScope(SupervisorJob() + dispatcher)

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

  override fun invalidate() {
    scope.cancel()
    super.invalidate()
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
  }
}
