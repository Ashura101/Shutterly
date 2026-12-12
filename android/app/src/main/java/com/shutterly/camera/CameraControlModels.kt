package com.shutterly.camera

import androidx.camera.core.MeteringPoint
import com.shutterly.camera.capabilities.SizeInfo
import com.shutterly.media.PhotoSaveRequest
import com.shutterly.media.PreservedExifMetadata

/** Supported photo flash and continuous torch modes. */
enum class CameraFlashMode {
  OFF,
  AUTO,
  ON,
  TORCH;

  companion object {
    fun fromString(value: String?): CameraFlashMode {
      val normalized = value?.trim()?.uppercase()
      return entries.firstOrNull { it.name == normalized }
          ?: throw IllegalArgumentException(
              "Unsupported flash mode '$value'. Expected one of: OFF, AUTO, ON, TORCH.",
          )
    }
  }
}

/** Lifecycle status of tap-to-focus / AF metering. */
enum class CameraFocusState {
  IDLE,
  FOCUSING,
  LOCKED,
  FAILED,
  FIXED_FOCUS,
  UNSUPPORTED,
}

/** Zoom state returned by zoom control operations. */
data class CameraZoomState(
    val cameraId: String,
    val zoomRatio: Float,
    val linearZoom: Float,
    val minZoomRatio: Float,
    val maxZoomRatio: Float,
    val isFixedFocus: Boolean,
)

/** Focus/metering result returned by tap-to-focus or cancel operations. */
data class CameraFocusStateResult(
    val cameraId: String,
    val state: CameraFocusState,
    val normalizedX: Float?,
    val normalizedY: Float?,
    val isFixedFocus: Boolean,
    val isFocusSuccessful: Boolean?,
    val aeMetered: Boolean,
)

/** Exposure compensation state returned by EV adjustment operations. */
data class CameraExposureState(
    val cameraId: String,
    val exposureCompensationIndex: Int,
    val minIndex: Int,
    val maxIndex: Int,
    val stepEv: Double,
    val exposureCompensationEv: Double,
    val isSupported: Boolean,
)

/** Flash / torch state returned by flash mode updates. */
data class CameraFlashState(
    val cameraId: String,
    val requestedMode: CameraFlashMode,
    val activeMode: CameraFlashMode,
    val hasFlashUnit: Boolean,
    val isTorchEnabled: Boolean,
)

/** Emitted (throttled) when camera session state or surface attachment changes. */
data class CameraStateChangedEvent(
    val sessionState: String,
    val isPreviewActive: Boolean,
    val activeCameraId: String?,
    val lensFacing: String?,
    val hasAttachedSurface: Boolean,
    val hasBoundImageCapture: Boolean,
    val hasBoundVideoCapture: Boolean = false,
    val hasBoundImageAnalysis: Boolean = false,
    val activeCaptureFormat: String = StillCaptureFormat.JPEG.name,
    val isFullResStillMode: Boolean = false,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val recoverable: Boolean? = null,
    val recoveryAttempt: Int? = null,
    val timestampMs: Long = 0L,
)

/** Emitted (throttled) when tap-to-focus / metering state updates. */
data class FocusStateChangedEvent(
    val cameraId: String?,
    val state: String,
    val normalizedX: Double? = null,
    val normalizedY: Double? = null,
    val isFixedFocus: Boolean = false,
    val isFocusSuccessful: Boolean? = null,
    val aeMetered: Boolean = false,
    val timestampMs: Long = 0L,
)

/** Emitted (throttled) when zoom ratio or linear zoom changes. */
data class ZoomChangedEvent(
    val cameraId: String,
    val zoomRatio: Double,
    val linearZoom: Double,
    val minZoomRatio: Double,
    val maxZoomRatio: Double,
    val isFixedFocus: Boolean,
    val timestampMs: Long = 0L,
)

/** Options configuring a still photo capture (`JPEG`, `RAW`, `JPEG+RAW`, or `HEIF`). */
data class CapturePhotoOptions(
    val aspectRatio: String? = null,
    val flashMode: CameraFlashMode? = null,
    val rotationDegrees: Int? = null,
    val format: StillCaptureFormat? = null,
    val targetResolution: SizeInfo? = null,
)

/** Metadata returned after capturing and persisting a still photo (or JPEG+RAW pair) to MediaStore. */
data class PhotoCaptureResult(
    val mediaUri: String,
    val thumbnailUri: String?,
    val thumbnailWidth: Int,
    val thumbnailHeight: Int,
    val displayName: String,
    val relativePath: String,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val captureDurationMs: Long,
    val capturedAtMs: Long,
    val cameraId: String,
    val lensFacing: String,
    val aspectRatio: String,
    val flashMode: CameraFlashMode,
    val exif: PreservedExifMetadata,
    val mimeType: String = PhotoSaveRequest.MIME_TYPE_JPEG,
    val captureFormat: StillCaptureFormat = StillCaptureFormat.JPEG,
    val captureGroupId: String = "",
    val rawMediaUri: String? = null,
    val rawDisplayName: String? = null,
    val rawFileSizeBytes: Long? = null,
    val rawWidth: Int? = null,
    val rawHeight: Int? = null,
)

/** Emitted immediately when camera shutter exposure begins for audio/haptic/UI feedback. */
data class ShutterEvent(
    val cameraId: String,
    val lensFacing: String,
    val aspectRatio: String,
    val flashMode: String,
    val timestampMs: Long = 0L,
)

/** Lifecycle status of active or finalized MP4 video recording. */
enum class CameraVideoRecordingState {
  IDLE,
  STARTING,
  RECORDING,
  PAUSED,
  FINALIZING,
  FINALIZED,
  ERROR,
}

/** Options configuring an MP4 video recording session. */
data class StartVideoRecordingOptions(
    val enableAudio: Boolean = true,
    val rotationDegrees: Int? = null,
    val audioInputId: String? = null,
)

/** Snapshot of active or idle video recording state returned by recording controls. */
data class VideoRecordingStatus(
    val state: CameraVideoRecordingState,
    val cameraId: String?,
    val lensFacing: String?,
    val isRecording: Boolean,
    val isPaused: Boolean,
    val hasAudio: Boolean,
    val audioPermissionGranted: Boolean,
    val mutedFallback: Boolean,
    val elapsedDurationMs: Long,
    val bytesWritten: Long,
    val outputUri: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val activeAudioInputId: String? = null,
    val activeAudioInputName: String? = null,
    val activeAudioInputType: String? = null,
    val audioFallbackToBuiltin: Boolean = false,
)

/** Finalized MP4 video recording metadata returned after MediaStore persistence. */
data class VideoRecordingResult(
    val mediaUri: String,
    val thumbnailUri: String?,
    val thumbnailWidth: Int,
    val thumbnailHeight: Int,
    val displayName: String,
    val relativePath: String,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val hasAudio: Boolean,
    val audioPermissionGranted: Boolean,
    val mutedFallback: Boolean,
    val recordedAtMs: Long,
    val cameraId: String,
    val lensFacing: String,
    val activeAudioInputId: String? = null,
    val activeAudioInputName: String? = null,
    val activeAudioInputType: String? = null,
    val audioFallbackToBuiltin: Boolean = false,
)

/** Video recording telemetry event emitted on state transitions and throttled progress ticks. */
data class VideoRecordingEvent(
    val state: CameraVideoRecordingState,
    val cameraId: String?,
    val lensFacing: String?,
    val isRecording: Boolean,
    val isPaused: Boolean,
    val hasAudio: Boolean,
    val audioPermissionGranted: Boolean,
    val mutedFallback: Boolean,
    val elapsedDurationMs: Long,
    val bytesWritten: Long,
    val outputUri: String? = null,
    val thumbnailUri: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val timestampMs: Long = 0L,
    val activeAudioInputId: String? = null,
    val activeAudioInputName: String? = null,
    val activeAudioInputType: String? = null,
    val audioFallbackToBuiltin: Boolean = false,
)

/** Listener for throttled camera session, focus, zoom, shutter, and video recording events. */
interface CameraSessionEventListener {
  fun onCameraStateChanged(event: CameraStateChangedEvent) {}

  fun onFocusStateChanged(event: FocusStateChangedEvent) {}

  fun onZoomChanged(event: ZoomChangedEvent) {}

  fun onShutter(event: ShutterEvent) {}

  fun onVideoRecordingEvent(event: VideoRecordingEvent) {}

  fun onProTelemetryChanged(event: ProTelemetryEvent) {}

  fun onBurstCaptureEvent(event: BurstCaptureEvent) {}

  fun onHistogramUpdated(event: HistogramUpdatedEvent) {}

  fun onAudioInputsChanged(event: AudioInputsSnapshot) {}
}

/** Provides CameraX [MeteringPoint] instances from normalized `[0..1]` preview coordinates. */
fun interface PreviewMeteringPointSource {
  fun createMeteringPoint(normalizedX: Float, normalizedY: Float): MeteringPoint?
}
