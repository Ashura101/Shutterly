package com.shutterly.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.RggbChannelVector
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.MeteringPoint
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.google.common.util.concurrent.ListenableFuture
import com.shutterly.camera.capabilities.AndroidCameraCharacteristicsSource
import com.shutterly.camera.capabilities.AndroidCameraXExtensionProber
import com.shutterly.camera.capabilities.CameraCapabilityInspector
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import com.shutterly.camera.capabilities.FloatRangeInfo
import com.shutterly.camera.capabilities.IntRangeInfo
import com.shutterly.camera.capabilities.SizeInfo
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Exception thrown when an in-flight CameraX control operation is superseded or cancelled. */
internal class CameraOperationCancelledException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** Raw CameraX zoom snapshot decoupled from Android LiveData for unit testing. */
internal data class RawZoomState(
    val zoomRatio: Float,
    val linearZoom: Float,
    val minZoomRatio: Float,
    val maxZoomRatio: Float,
)

/** Raw CameraX exposure compensation capability and active index. */
internal data class RawExposureCapability(
    val isSupported: Boolean,
    val range: IntRangeInfo,
    val stepEv: Double,
    val currentIndex: Int,
)

/** Normalized CameraX camera state event decoupled from Android LiveData for unit testing. */
internal data class CameraHardwareStateEvent(
    val isOpen: Boolean,
    val isClosed: Boolean,
    val errorCode: CameraErrorCode? = null,
    val errorMessage: String? = null,
    val isRecoverableError: Boolean = false,
)

/** Normalized CameraX [VideoRecordEvent] decoupled from CameraX classes for unit testing. */
internal sealed interface VideoRecordHardwareEvent {
  data class Started(val elapsedDurationMs: Long = 0L, val bytesWritten: Long = 0L) :
      VideoRecordHardwareEvent

  data class Status(val elapsedDurationMs: Long, val bytesWritten: Long) : VideoRecordHardwareEvent

  data class Paused(val elapsedDurationMs: Long, val bytesWritten: Long) : VideoRecordHardwareEvent

  data class Resumed(val elapsedDurationMs: Long, val bytesWritten: Long) :
      VideoRecordHardwareEvent

  data class Finalized(
      val outputFile: File,
      val elapsedDurationMs: Long,
      val bytesWritten: Long,
      val errorCode: Int = 0,
      val errorMessage: String? = null,
      val hasError: Boolean = false,
  ) : VideoRecordHardwareEvent
}

/** Control handle for an in-progress CameraX [Recording]. */
internal interface ActiveVideoRecording {
  fun pause()

  fun resume()

  fun stop()
}

/** Result returned after simultaneous RAW+JPEG capture to two staging files. */
internal data class RawJpegCaptureFilesResult(
    val rawFilePath: String,
    val rawFileSizeBytes: Long,
    val rawWidth: Int,
    val rawHeight: Int,
    val jpegFilePath: String,
    val jpegFileSizeBytes: Long,
    val jpegWidth: Int,
    val jpegHeight: Int,
    val captureDurationMs: Long,
    val cameraId: String,
)

/** Result of binding Preview + ImageCapture + VideoCapture (+ optional ImageAnalysis). */
internal data class BoundUseCaseResult<T>(
    val camera: T,
    val hasBoundImageCapture: Boolean,
    val hasBoundVideoCapture: Boolean,
    val hasBoundImageAnalysis: Boolean = false,
)

/**
 * Attempts to bind Preview + ImageCapture + VideoCapture together, falling back cleanly if a
 * lens/stream combination cannot bind ImageCapture and VideoCapture simultaneously.
 */
internal fun <T> bindWithStreamFallback(
    preferVideoOnFallback: Boolean,
    bindBoth: () -> T,
    bindImageOnly: () -> T,
    bindVideoOnly: () -> T,
    onFallback: (Throwable) -> Unit = {},
): BoundUseCaseResult<T> {
  return try {
    BoundUseCaseResult(
        camera = bindBoth(),
        hasBoundImageCapture = true,
        hasBoundVideoCapture = true,
    )
  } catch (t: IllegalArgumentException) {
    onFallback(t)
    if (preferVideoOnFallback) {
      BoundUseCaseResult(
          camera = bindVideoOnly(),
          hasBoundImageCapture = false,
          hasBoundVideoCapture = true,
      )
    } else {
      BoundUseCaseResult(
          camera = bindImageOnly(),
          hasBoundImageCapture = true,
          hasBoundVideoCapture = false,
      )
    }
  }
}

internal fun <T> bindWithStreamPolicy(
    streamBindingMode: StreamBindingMode,
    preferVideoOnFallback: Boolean,
    enableImageAnalysis: Boolean = false,
    bindBoth: () -> T,
    bindImageOnly: () -> T,
    bindVideoOnly: () -> T,
    bindBothWithAnalysis: () -> T = bindBoth,
    bindImageWithAnalysis: () -> T = bindImageOnly,
    bindVideoWithAnalysis: () -> T = bindVideoOnly,
    onFallback: (Throwable) -> Unit = {},
): BoundUseCaseResult<T> {
  if (!enableImageAnalysis) {
    return when (streamBindingMode) {
      StreamBindingMode.STILL_FULL_RES ->
          BoundUseCaseResult(
              camera = bindImageOnly(),
              hasBoundImageCapture = true,
              hasBoundVideoCapture = false,
              hasBoundImageAnalysis = false,
          )
      StreamBindingMode.VIDEO_ONLY ->
          BoundUseCaseResult(
              camera = bindVideoOnly(),
              hasBoundImageCapture = false,
              hasBoundVideoCapture = true,
              hasBoundImageAnalysis = false,
          )
      StreamBindingMode.PHOTO_AND_VIDEO ->
          bindWithStreamFallback(
              preferVideoOnFallback = preferVideoOnFallback,
              bindBoth = bindBoth,
              bindImageOnly = bindImageOnly,
              bindVideoOnly = bindVideoOnly,
              onFallback = onFallback,
          )
    }
  }

  return when (streamBindingMode) {
    StreamBindingMode.STILL_FULL_RES ->
        try {
          BoundUseCaseResult(
              camera = bindImageWithAnalysis(),
              hasBoundImageCapture = true,
              hasBoundVideoCapture = false,
              hasBoundImageAnalysis = true,
          )
        } catch (t: IllegalArgumentException) {
          onFallback(t)
          BoundUseCaseResult(
              camera = bindImageOnly(),
              hasBoundImageCapture = true,
              hasBoundVideoCapture = false,
              hasBoundImageAnalysis = false,
          )
        }
    StreamBindingMode.VIDEO_ONLY ->
        try {
          BoundUseCaseResult(
              camera = bindVideoWithAnalysis(),
              hasBoundImageCapture = false,
              hasBoundVideoCapture = true,
              hasBoundImageAnalysis = true,
          )
        } catch (t: IllegalArgumentException) {
          onFallback(t)
          BoundUseCaseResult(
              camera = bindVideoOnly(),
              hasBoundImageCapture = false,
              hasBoundVideoCapture = true,
              hasBoundImageAnalysis = false,
          )
        }
    StreamBindingMode.PHOTO_AND_VIDEO ->
        try {
          BoundUseCaseResult(
              camera = bindBothWithAnalysis(),
              hasBoundImageCapture = true,
              hasBoundVideoCapture = true,
              hasBoundImageAnalysis = true,
          )
        } catch (t: IllegalArgumentException) {
          onFallback(t)
          try {
            if (preferVideoOnFallback) {
              BoundUseCaseResult(
                  camera = bindVideoWithAnalysis(),
                  hasBoundImageCapture = false,
                  hasBoundVideoCapture = true,
                  hasBoundImageAnalysis = true,
              )
            } else {
              BoundUseCaseResult(
                  camera = bindImageWithAnalysis(),
                  hasBoundImageCapture = true,
                  hasBoundVideoCapture = false,
                  hasBoundImageAnalysis = true,
              )
            }
          } catch (fallbackError: IllegalArgumentException) {
            onFallback(fallbackError)
            bindWithStreamFallback(
                preferVideoOnFallback = preferVideoOnFallback,
                bindBoth = bindBoth,
                bindImageOnly = bindImageOnly,
                bindVideoOnly = bindVideoOnly,
                onFallback = onFallback,
            )
          }
        }
  }
}

/** Callbacks delivered when the host [LifecycleOwner] moves between background and foreground. */
internal interface SessionLifecycleCallbacks {
  fun onForegroundStarted(isResumed: Boolean)

  fun onBackgroundStopped()

  fun onLifecycleDestroyed()
}

/** Handle to an active bound camera session (Preview + ImageCapture + VideoCapture + CameraControl). */
internal interface BoundCameraSession {
  val resolvedCameraId: String?

  val hasBoundImageCapture: Boolean
    get() = true

  val hasBoundVideoCapture: Boolean
    get() = false

  val hasBoundImageAnalysis: Boolean
    get() = false

  val boundAudioSource: Int
    get() = MediaRecorder.AudioSource.CAMCORDER

  val boundOutputFormat: StillCaptureFormat
    get() = StillCaptureFormat.JPEG

  fun supportsRawOutput(): Boolean = false

  fun supportsSimultaneousRawJpeg(): Boolean = false

  fun setSurfaceProvider(provider: Preview.SurfaceProvider?)

  fun setImageAnalyzer(executor: Executor, analyzer: (ImageProxy) -> Unit) {}

  fun clearImageAnalyzer() {}

  fun observeCameraState(onEvent: (CameraHardwareStateEvent) -> Unit): () -> Unit

  fun observeZoomState(onZoomChanged: (RawZoomState) -> Unit): () -> Unit = { }

  fun getZoomRange(): FloatRangeInfo? = null

  fun getCurrentZoomState(): RawZoomState? = null

  suspend fun setZoomRatio(zoomRatio: Float)

  suspend fun setLinearZoom(linearZoom: Float)

  fun isFocusMeteringSupported(point: MeteringPoint, flags: Int): Boolean = true

  suspend fun startFocusAndMetering(
      point: MeteringPoint,
      flags: Int,
      autoCancelSeconds: Long = 5L,
  ): Boolean

  suspend fun cancelFocusAndMetering()

  fun getExposureCapability(): RawExposureCapability? = null

  suspend fun setExposureCompensationIndex(index: Int): Int

  fun hasFlashUnit(): Boolean = false

  fun setImageCaptureFlashMode(flashMode: Int)

  suspend fun setTorchEnabled(enabled: Boolean)

  fun setTargetRotation(surfaceRotation: Int) {}

  fun setVideoTargetRotation(surfaceRotation: Int) {}

  fun observeCaptureTelemetry(onTelemetry: (LiveCaptureTelemetry) -> Unit): () -> Unit = {}

  suspend fun applyCamera2CaptureRequestOptions(request: Camera2ManualCaptureRequest) {}

  suspend fun clearCamera2CaptureRequestOptions() {}

  suspend fun captureJpegToFile(outputFile: File): SmokeCaptureResult

  suspend fun captureJpegToFile(
      outputFile: File,
      onShutter: (() -> Unit)?,
  ): SmokeCaptureResult = captureJpegToFile(outputFile)

  suspend fun captureRawToFile(
      outputFile: File,
      rotationDegrees: Int,
      description: String?,
      onShutter: (() -> Unit)?,
  ): SmokeCaptureResult {
    throw CameraSessionException("RAW_SENSOR capture is not supported by this session backend.")
  }

  suspend fun captureRawAndJpegToFiles(
      rawOutputFile: File,
      jpegOutputFile: File,
      onShutter: (() -> Unit)?,
  ): RawJpegCaptureFilesResult {
    throw CameraSessionException("Simultaneous JPEG+RAW capture is not supported by this session backend.")
  }

  fun startVideoRecording(
      outputFile: File,
      withAudioEnabled: Boolean,
      onEvent: (VideoRecordHardwareEvent) -> Unit,
  ): ActiveVideoRecording {
    throw CameraSessionException("VideoCapture is not bound for the active session.")
  }

  fun startVideoRecording(
      outputFile: File,
      withAudioEnabled: Boolean,
      audioSource: Int,
      onEvent: (VideoRecordHardwareEvent) -> Unit,
  ): ActiveVideoRecording = startVideoRecording(outputFile, withAudioEnabled, onEvent)
}

/** Abstraction over CameraX/Camera2 platform APIs so [CameraSessionManager] is JVM-testable. */
internal interface CameraSessionBackend {
  suspend fun inspectCapabilities(): CameraCapabilityMatrixSnapshot

  suspend fun bindSession(
      lifecycleOwner: LifecycleOwner,
      cameraId: String?,
      lensFacing: String,
      aspectRatio: String,
      surfaceProvider: Preview.SurfaceProvider?,
      preferVideoOnFallback: Boolean = false,
      streamBindingMode: StreamBindingMode = StreamBindingMode.PHOTO_AND_VIDEO,
      stillOutputFormat: StillCaptureFormat = StillCaptureFormat.JPEG,
      targetStillSize: SizeInfo? = null,
      enableImageAnalysis: Boolean = false,
      videoConfig: ResolvedVideoConfig = ResolvedVideoConfig(),
      videoAudioSource: Int = MediaRecorder.AudioSource.CAMCORDER,
  ): BoundCameraSession

  fun unbindAll()

  fun registerLifecycleObserver(
      lifecycleOwner: LifecycleOwner,
      callbacks: SessionLifecycleCallbacks,
  ): () -> Unit

  fun isLifecycleAtLeastStarted(lifecycleOwner: LifecycleOwner): Boolean
}

internal class AndroidCameraXSessionBackend(
    private val appContext: Context,
    private val ioExecutor: Executor,
    private val dngFileWriter: DngFileWriter = AndroidDngFileWriter,
) : CameraSessionBackend {

  private var cameraProvider: ProcessCameraProvider? = null

  override suspend fun inspectCapabilities(): CameraCapabilityMatrixSnapshot {
    val cameraManager =
        appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: throw CameraSessionException("Android CameraManager service unavailable")
    val inspector =
        CameraCapabilityInspector(
            characteristicsSource = AndroidCameraCharacteristicsSource(cameraManager),
            extensionProber = AndroidCameraXExtensionProber(appContext, ioExecutor),
        )
    return inspector.inspect()
  }

  @OptIn(ExperimentalCamera2Interop::class)
  override suspend fun bindSession(
      lifecycleOwner: LifecycleOwner,
      cameraId: String?,
      lensFacing: String,
      aspectRatio: String,
      surfaceProvider: Preview.SurfaceProvider?,
      preferVideoOnFallback: Boolean,
      streamBindingMode: StreamBindingMode,
      stillOutputFormat: StillCaptureFormat,
      targetStillSize: SizeInfo?,
      enableImageAnalysis: Boolean,
      videoConfig: ResolvedVideoConfig,
      videoAudioSource: Int,
  ): BoundCameraSession {
    val provider = getOrCreateProvider()
    provider.unbindAll()

    val selector = buildCameraSelector(cameraId, lensFacing)
    val previewResolutionSelector = buildResolutionSelector(aspectRatio)
    val effectiveStillFormat =
        when (stillOutputFormat) {
          StillCaptureFormat.HEIF -> StillCaptureFormat.JPEG // Captured as high-res JPEG then encoded to HEIC
          else -> stillOutputFormat
        }
    val imageResolutionSelector =
        buildImageResolutionSelector(
            aspectRatio = aspectRatio,
            stillOutputFormat = effectiveStillFormat,
            streamBindingMode = streamBindingMode,
            targetStillSize = targetStillSize,
        )

    val selectedCameraInfo =
        runCatching { selector.filter(provider.availableCameraInfos).firstOrNull() }.getOrNull()
    val supportedImageFormats =
        selectedCameraInfo?.let { info ->
          ImageCapture.getImageCaptureCapabilities(info).supportedOutputFormats
        }
    if (effectiveStillFormat == StillCaptureFormat.RAW &&
        supportedImageFormats != null &&
        !supportedImageFormats.contains(ImageCapture.OUTPUT_FORMAT_RAW)) {
      throw CameraSessionException("RAW_SENSOR output is not supported on cameraId=$cameraId.")
    }
    if (effectiveStillFormat == StillCaptureFormat.JPEG_RAW &&
        supportedImageFormats != null &&
        !supportedImageFormats.contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)) {
      throw CameraSessionException("Simultaneous JPEG+RAW output is not supported on cameraId=$cameraId.")
    }

    val telemetryListeners = CopyOnWriteArraySet<(LiveCaptureTelemetry) -> Unit>()
    val lastColorSpaceTransform = AtomicReference<ColorSpaceTransform?>(null)
    val captureResultCache = TotalCaptureResultCache()

    val sessionCaptureCallback =
        object : CameraCaptureSession.CaptureCallback() {
          override fun onCaptureCompleted(
              session: CameraCaptureSession,
              request: CaptureRequest,
              result: TotalCaptureResult,
          ) {
            runCatching {
              result.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)?.let {
                lastColorSpaceTransform.set(it)
              }
              val sensorTs = result.get(CaptureResult.SENSOR_TIMESTAMP)
              val physicalId =
                  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching {
                      result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID)
                    }.getOrNull()
                  } else {
                    null
                  }
              if (sensorTs != null && sensorTs > 0L) {
                captureResultCache.record(sensorTs, result, physicalId)
              }
              val telemetry = extractLiveTelemetry(result)
              telemetryListeners.forEach { listener -> listener(telemetry) }
            }
          }
        }

    val previewBuilder = Preview.Builder().setResolutionSelector(previewResolutionSelector)
    if (videoConfig.hdrMode.isTenBitHdr && streamBindingMode == StreamBindingMode.VIDEO_ONLY) {
      previewBuilder.setDynamicRange(DynamicRange.UNSPECIFIED)
    }
    Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(sessionCaptureCallback)
    val preview =
        previewBuilder.build().also { useCase ->
          surfaceProvider?.let { useCase.setSurfaceProvider(it) }
        }
    val imageCaptureBuilder =
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(imageResolutionSelector)
    when (effectiveStillFormat) {
      StillCaptureFormat.RAW -> imageCaptureBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW)
      StillCaptureFormat.JPEG_RAW ->
          imageCaptureBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
      else -> imageCaptureBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_JPEG)
    }
    Camera2Interop.Extender(imageCaptureBuilder).setSessionCaptureCallback(sessionCaptureCallback)
    val imageCapture = imageCaptureBuilder.build()
    val recorder = buildConfiguredRecorder(videoConfig, videoAudioSource)
    val videoCapture = buildConfiguredVideoCapture(recorder, videoConfig)
    val imageAnalysis =
        if (enableImageAnalysis) {
          ImageAnalysis.Builder()
              .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
              .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
              .setResolutionSelector(buildAnalysisResolutionSelector(aspectRatio))
              .build()
        } else {
          null
        }

    val boundResult =
        bindWithStreamPolicy(
            streamBindingMode = streamBindingMode,
            preferVideoOnFallback = preferVideoOnFallback,
            enableImageAnalysis = imageAnalysis != null,
            bindBoth = {
              provider.unbindAll()
              provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture, videoCapture)
            },
            bindImageOnly = {
              provider.unbindAll()
              provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            },
            bindVideoOnly = {
              provider.unbindAll()
              provider.bindToLifecycle(lifecycleOwner, selector, preview, videoCapture)
            },
            bindBothWithAnalysis = {
              provider.unbindAll()
              provider.bindToLifecycle(
                  lifecycleOwner,
                  selector,
                  preview,
                  imageCapture,
                  videoCapture,
                  imageAnalysis!!,
              )
            },
            bindImageWithAnalysis = {
              provider.unbindAll()
              provider.bindToLifecycle(
                  lifecycleOwner,
                  selector,
                  preview,
                  imageCapture,
                  imageAnalysis!!,
              )
            },
            bindVideoWithAnalysis = {
              provider.unbindAll()
              provider.bindToLifecycle(
                  lifecycleOwner,
                  selector,
                  preview,
                  videoCapture,
                  imageAnalysis!!,
              )
            },
            onFallback = { error ->
              Log.w(
                  TAG,
                  "Stream bind fallback triggered for cameraId=$cameraId " +
                      "(mode=$streamBindingMode, analysis=${imageAnalysis != null}, " +
                      "preferVideo=$preferVideoOnFallback): ${error.message}",
              )
            },
        )

    val camera = boundResult.camera
    val resolvedId =
        try {
          Camera2CameraInfo.from(camera.cameraInfo).cameraId
        } catch (_: Throwable) {
          cameraId
        }

    return AndroidBoundCameraSession(
        appContext = appContext,
        camera = camera,
        preview = preview,
        imageCapture = if (boundResult.hasBoundImageCapture) imageCapture else null,
        videoCapture = if (boundResult.hasBoundVideoCapture) videoCapture else null,
        imageAnalysis = if (boundResult.hasBoundImageAnalysis) imageAnalysis else null,
        resolvedCameraId = resolvedId,
        boundOutputFormat = stillOutputFormat,
        boundAudioSource = videoAudioSource,
        ioExecutor = ioExecutor,
        telemetryListeners = telemetryListeners,
        colorSpaceTransformProvider = { lastColorSpaceTransform.get() },
        captureResultCache = captureResultCache,
        dngFileWriter = dngFileWriter,
    )
  }

  override fun unbindAll() {
    cameraProvider?.unbindAll()
  }

  override fun registerLifecycleObserver(
      lifecycleOwner: LifecycleOwner,
      callbacks: SessionLifecycleCallbacks,
  ): () -> Unit {
    val lifecycle = lifecycleOwner.lifecycle
    val observer =
        object : DefaultLifecycleObserver {
          override fun onStart(owner: LifecycleOwner) {
            callbacks.onForegroundStarted(isResumed = false)
          }

          override fun onResume(owner: LifecycleOwner) {
            callbacks.onForegroundStarted(isResumed = true)
          }

          override fun onStop(owner: LifecycleOwner) {
            callbacks.onBackgroundStopped()
          }

          override fun onDestroy(owner: LifecycleOwner) {
            callbacks.onLifecycleDestroyed()
          }
        }
    lifecycle.addObserver(observer)
    return { lifecycle.removeObserver(observer) }
  }

  override fun isLifecycleAtLeastStarted(lifecycleOwner: LifecycleOwner): Boolean =
      lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

  private suspend fun getOrCreateProvider(): ProcessCameraProvider {
    cameraProvider?.let { return it }
    val provider = ProcessCameraProvider.getInstance(appContext).await(ioExecutor)
    cameraProvider = provider
    return provider
  }

  @OptIn(ExperimentalCamera2Interop::class)
  private fun buildCameraSelector(cameraId: String?, lensFacing: String): CameraSelector {
    val trimmedId = cameraId?.trim()?.takeIf(String::isNotEmpty)
    if (trimmedId != null) {
      return CameraSelector.Builder()
          .addCameraFilter { cameraInfos ->
            cameraInfos.filter { info ->
              Camera2CameraInfo.from(info).cameraId == trimmedId
            }
          }
          .build()
    }
    return if (lensFacing.equals("FRONT", ignoreCase = true)) {
      CameraSelector.DEFAULT_FRONT_CAMERA
    } else {
      CameraSelector.DEFAULT_BACK_CAMERA
    }
  }

  private fun buildResolutionSelector(aspectRatio: String): ResolutionSelector {
    val strategy =
        when (aspectRatio) {
          "16:9" ->
              AspectRatioStrategy(
                  AspectRatio.RATIO_16_9,
                  AspectRatioStrategy.FALLBACK_RULE_AUTO,
              )
          else ->
              AspectRatioStrategy(
                  AspectRatio.RATIO_4_3,
                  AspectRatioStrategy.FALLBACK_RULE_AUTO,
              )
        }
    return ResolutionSelector.Builder().setAspectRatioStrategy(strategy).build()
  }

  private fun buildConfiguredRecorder(
      videoConfig: ResolvedVideoConfig,
      videoAudioSource: Int,
  ): Recorder {
    val preferredQuality = videoConfig.resolution.toCameraXQuality()
    val orderedQualities =
        (listOf(preferredQuality, Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)).distinct()
    val qualitySelector =
        QualitySelector.fromOrderedList(
            orderedQualities,
            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
        )
    // CameraX 1.5.2 automatically encodes HEVC Main10 when DynamicRange is 10-bit HDR and
    // uses CamcorderProfile / CodecCapabilities for SDR streams via public Recorder.Builder APIs.
    val capabilitiesSource =
        if (videoConfig.codec == VideoCodec.HEVC && !videoConfig.hdrMode.isTenBitHdr) {
          Recorder.VIDEO_CAPABILITIES_SOURCE_CODEC_CAPABILITIES
        } else {
          Recorder.VIDEO_CAPABILITIES_SOURCE_CAMCORDER_PROFILE
        }
    return Recorder.Builder()
        .setExecutor(ioExecutor)
        .setQualitySelector(qualitySelector)
        .setVideoCapabilitiesSource(capabilitiesSource)
        .setTargetVideoEncodingBitRate(videoConfig.targetBitrateBps)
        .setAudioSource(videoAudioSource)
        .build()
  }

  @OptIn(ExperimentalCamera2Interop::class)
  private fun buildConfiguredVideoCapture(
      recorder: Recorder,
      videoConfig: ResolvedVideoConfig,
  ): VideoCapture<Recorder> {
    val builder =
        VideoCapture.Builder(recorder)
            .setVideoStabilizationEnabled(videoConfig.stabilizationMode.enablesEis)
            .setTargetFrameRate(
                Range(videoConfig.targetFpsRange.min, videoConfig.targetFpsRange.max),
            )
    if (videoConfig.hdrMode.isTenBitHdr) {
      builder.setDynamicRange(videoConfig.hdrMode.toDynamicRange())
    }
    val extender = Camera2Interop.Extender(builder)
    extender.setCaptureRequestOption(
        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
        if (videoConfig.stabilizationMode.enablesEis) {
          CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
        } else {
          CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
        },
    )
    if (videoConfig.supportedStabilizationModes.any { it.enablesOis }) {
      extender.setCaptureRequestOption(
          CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
          if (videoConfig.stabilizationMode.enablesOis) {
            CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
          } else {
            CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF
          },
      )
    }
    return builder.build()
  }

  private fun buildAnalysisResolutionSelector(aspectRatio: String): ResolutionSelector {
    val is16x9 = aspectRatio == "16:9"
    val aspectStrategy =
        AspectRatioStrategy(
            if (is16x9) AspectRatio.RATIO_16_9 else AspectRatio.RATIO_4_3,
            AspectRatioStrategy.FALLBACK_RULE_AUTO,
        )
    val targetSize = if (is16x9) Size(640, 360) else Size(640, 480)
    return ResolutionSelector.Builder()
        .setAspectRatioStrategy(aspectStrategy)
        .setResolutionStrategy(
            ResolutionStrategy(
                targetSize,
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
            ),
        )
        .build()
  }

  private fun buildImageResolutionSelector(
      aspectRatio: String,
      stillOutputFormat: StillCaptureFormat,
      streamBindingMode: StreamBindingMode,
      targetStillSize: SizeInfo?,
  ): ResolutionSelector {
    if (stillOutputFormat == StillCaptureFormat.RAW ||
        stillOutputFormat == StillCaptureFormat.JPEG_RAW) {
      return ResolutionSelector.Builder()
          .setAspectRatioStrategy(
              AspectRatioStrategy(
                  AspectRatio.RATIO_4_3,
                  AspectRatioStrategy.FALLBACK_RULE_AUTO,
              ),
          )
          .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
          .build()
    }

    val aspectStrategy =
        when (aspectRatio) {
          "16:9" ->
              AspectRatioStrategy(
                  AspectRatio.RATIO_16_9,
                  AspectRatioStrategy.FALLBACK_RULE_AUTO,
              )
          else ->
              AspectRatioStrategy(
                  AspectRatio.RATIO_4_3,
                  AspectRatioStrategy.FALLBACK_RULE_AUTO,
              )
        }
    val builder = ResolutionSelector.Builder().setAspectRatioStrategy(aspectStrategy)
    if (targetStillSize != null && targetStillSize.width > 0 && targetStillSize.height > 0) {
      builder.setResolutionStrategy(
          ResolutionStrategy(
              Size(targetStillSize.width, targetStillSize.height),
              ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
          ),
      )
    } else if (streamBindingMode == StreamBindingMode.STILL_FULL_RES) {
      builder.setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
    }
    return builder.build()
  }

  private suspend fun <T> ListenableFuture<T>.await(executor: Executor): T =
      suspendCancellableCoroutine { continuation ->
        addListener(
            {
              try {
                continuation.resume(get())
              } catch (t: Throwable) {
                continuation.resumeWithException(t.cause ?: t)
              }
            },
            executor,
        )
      }

  private class AndroidBoundCameraSession(
      private val appContext: Context,
      private val camera: Camera,
      private val preview: Preview,
      private val imageCapture: ImageCapture?,
      private val videoCapture: VideoCapture<Recorder>?,
      private val imageAnalysis: ImageAnalysis?,
      override val resolvedCameraId: String?,
      override val boundOutputFormat: StillCaptureFormat,
      override val boundAudioSource: Int,
      private val ioExecutor: Executor,
      private val telemetryListeners: CopyOnWriteArraySet<(LiveCaptureTelemetry) -> Unit>,
      private val colorSpaceTransformProvider: () -> ColorSpaceTransform?,
      private val captureResultCache: TotalCaptureResultCache,
      private val dngFileWriter: DngFileWriter,
  ) : BoundCameraSession {

    override val hasBoundImageCapture: Boolean
      get() = imageCapture != null

    override val hasBoundVideoCapture: Boolean
      get() = videoCapture != null

    override val hasBoundImageAnalysis: Boolean
      get() = imageAnalysis != null

    override fun supportsRawOutput(): Boolean =
        runCatching {
          ImageCapture.getImageCaptureCapabilities(camera.cameraInfo)
              .supportedOutputFormats
              .contains(ImageCapture.OUTPUT_FORMAT_RAW)
        }.getOrDefault(false)

    override fun supportsSimultaneousRawJpeg(): Boolean =
        runCatching {
          ImageCapture.getImageCaptureCapabilities(camera.cameraInfo)
              .supportedOutputFormats
              .contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
        }.getOrDefault(false)

    override fun setSurfaceProvider(provider: Preview.SurfaceProvider?) {
      preview.setSurfaceProvider(provider)
    }

    override fun setImageAnalyzer(executor: Executor, analyzer: (ImageProxy) -> Unit) {
      imageAnalysis?.setAnalyzer(executor) { imageProxy -> analyzer(imageProxy) }
    }

    override fun clearImageAnalyzer() {
      imageAnalysis?.clearAnalyzer()
    }

    override fun observeCameraState(onEvent: (CameraHardwareStateEvent) -> Unit): () -> Unit {
      val liveData = camera.cameraInfo.cameraState
      val observer =
          Observer<CameraState> { state ->
            onEvent(mapCameraState(state))
          }
      liveData.observeForever(observer)
      return { liveData.removeObserver(observer) }
    }

    override fun observeZoomState(onZoomChanged: (RawZoomState) -> Unit): () -> Unit {
      val liveData = camera.cameraInfo.zoomState
      val observer =
          Observer<ZoomState> { state ->
            onZoomChanged(mapZoomState(state))
          }
      liveData.observeForever(observer)
      return { liveData.removeObserver(observer) }
    }

    override fun getZoomRange(): FloatRangeInfo? {
      val state = camera.cameraInfo.zoomState.value ?: return null
      return FloatRangeInfo(state.minZoomRatio, state.maxZoomRatio)
    }

    override fun getCurrentZoomState(): RawZoomState? =
        camera.cameraInfo.zoomState.value?.let(::mapZoomState)

    override suspend fun setZoomRatio(zoomRatio: Float) {
      camera.cameraControl.setZoomRatio(zoomRatio).awaitControl(ioExecutor)
    }

    override suspend fun setLinearZoom(linearZoom: Float) {
      camera.cameraControl.setLinearZoom(linearZoom).awaitControl(ioExecutor)
    }

    override fun isFocusMeteringSupported(point: MeteringPoint, flags: Int): Boolean {
      val action = FocusMeteringAction.Builder(point, flags).build()
      return camera.cameraInfo.isFocusMeteringSupported(action)
    }

    override suspend fun startFocusAndMetering(
        point: MeteringPoint,
        flags: Int,
        autoCancelSeconds: Long,
    ): Boolean {
      val builder = FocusMeteringAction.Builder(point, flags)
      if (autoCancelSeconds > 0L) {
        builder.setAutoCancelDuration(autoCancelSeconds, TimeUnit.SECONDS)
      } else {
        builder.disableAutoCancel()
      }
      val result = camera.cameraControl.startFocusAndMetering(builder.build()).awaitControl(ioExecutor)
      return result.isFocusSuccessful
    }

    override suspend fun cancelFocusAndMetering() {
      camera.cameraControl.cancelFocusAndMetering().awaitControl(ioExecutor)
    }

    override fun getExposureCapability(): RawExposureCapability {
      val exposureState = camera.cameraInfo.exposureState
      val range = exposureState.exposureCompensationRange
      return RawExposureCapability(
          isSupported = exposureState.isExposureCompensationSupported,
          range = IntRangeInfo(range.lower, range.upper),
          stepEv = exposureState.exposureCompensationStep.toDouble(),
          currentIndex = exposureState.exposureCompensationIndex,
      )
    }

    override suspend fun setExposureCompensationIndex(index: Int): Int =
        camera.cameraControl.setExposureCompensationIndex(index).awaitControl(ioExecutor)

    override fun hasFlashUnit(): Boolean = camera.cameraInfo.hasFlashUnit()

    override fun setImageCaptureFlashMode(flashMode: Int) {
      imageCapture?.flashMode = flashMode
    }

    override suspend fun setTorchEnabled(enabled: Boolean) {
      camera.cameraControl.enableTorch(enabled).awaitControl(ioExecutor)
    }

    override fun setTargetRotation(surfaceRotation: Int) {
      imageCapture?.targetRotation = surfaceRotation
    }

    override fun setVideoTargetRotation(surfaceRotation: Int) {
      videoCapture?.targetRotation = surfaceRotation
    }

    override fun observeCaptureTelemetry(onTelemetry: (LiveCaptureTelemetry) -> Unit): () -> Unit {
      telemetryListeners.add(onTelemetry)
      return { telemetryListeners.remove(onTelemetry) }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    override suspend fun applyCamera2CaptureRequestOptions(request: Camera2ManualCaptureRequest) {
      val camera2Control = Camera2CameraControl.from(camera.cameraControl)
      if (!request.hasAnyOverride) {
        camera2Control.clearCaptureRequestOptions().awaitControl(ioExecutor)
        return
      }
      val builder = CaptureRequestOptions.Builder()
      if (request.aeModeOff) {
        builder.setCaptureRequestOption(
            CaptureRequest.CONTROL_AE_MODE,
            CameraMetadata.CONTROL_AE_MODE_OFF,
        )
        request.sensorSensitivity?.let {
          builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, it)
        }
        request.sensorExposureTimeNs?.let {
          builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, it)
        }
      } else if (request.aeLock != null) {
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, request.aeLock)
      }

      if (request.afModeOff) {
        builder.setCaptureRequestOption(
            CaptureRequest.CONTROL_AF_MODE,
            CameraMetadata.CONTROL_AF_MODE_OFF,
        )
        request.lensFocusDistance?.let {
          builder.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, it)
        }
      }

      if (request.awbMode != null) {
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, request.awbMode)
      }
      if (request.useColorTemperatureCct && Build.VERSION.SDK_INT >= SDK_ANDROID_16) {
        builder.setCaptureRequestOption(
            CaptureRequest.COLOR_CORRECTION_MODE,
            CameraMetadata.COLOR_CORRECTION_MODE_CCT,
        )
        request.colorTemperatureKelvin?.let {
          builder.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_COLOR_TEMPERATURE, it)
        }
        builder.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_COLOR_TINT, 0)
      } else if (request.useTransformMatrix) {
        builder.setCaptureRequestOption(
            CaptureRequest.COLOR_CORRECTION_MODE,
            CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX,
        )
        request.rggbGains?.let { gains ->
          builder.setCaptureRequestOption(
              CaptureRequest.COLOR_CORRECTION_GAINS,
              RggbChannelVector(gains.red, gains.greenEven, gains.greenOdd, gains.blue),
          )
        }
        builder.setCaptureRequestOption(
            CaptureRequest.COLOR_CORRECTION_TRANSFORM,
            colorSpaceTransformProvider() ?: IDENTITY_COLOR_SPACE_TRANSFORM,
        )
      }

      camera2Control.setCaptureRequestOptions(builder.build()).awaitControl(ioExecutor)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    override suspend fun clearCamera2CaptureRequestOptions() {
      Camera2CameraControl.from(camera.cameraControl)
          .clearCaptureRequestOptions()
          .awaitControl(ioExecutor)
    }

    override suspend fun captureJpegToFile(outputFile: File): SmokeCaptureResult =
        captureJpegToFile(outputFile, onShutter = null)

    override suspend fun captureJpegToFile(
        outputFile: File,
        onShutter: (() -> Unit)?,
    ): SmokeCaptureResult {
      val boundImageCapture =
          imageCapture
              ?: throw CameraSessionException("ImageCapture is not bound for the active session.")
      val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
      val startedAtMs = System.currentTimeMillis()
      val cameraId = resolvedCameraId ?: "unknown"
      val shutterDispatched = AtomicBoolean(false)
      val completed = AtomicBoolean(false)

      return suspendCancellableCoroutine { continuation ->
        boundImageCapture.takePicture(
            outputOptions,
            ioExecutor,
            object : ImageCapture.OnImageSavedCallback {
              override fun onCaptureStarted() {
                if (shutterDispatched.compareAndSet(false, true)) {
                  onShutter?.invoke()
                }
              }

              override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                if (shutterDispatched.compareAndSet(false, true)) {
                  onShutter?.invoke()
                }
                if (!completed.compareAndSet(false, true) || !continuation.isActive) {
                  return
                }
                val durationMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(outputFile.absolutePath, bounds)
                continuation.resume(
                    SmokeCaptureResult(
                        filePath = outputFile.absolutePath,
                        fileSizeBytes = outputFile.length(),
                        width = bounds.outWidth.coerceAtLeast(0),
                        height = bounds.outHeight.coerceAtLeast(0),
                        captureDurationMs = durationMs,
                        cameraId = cameraId,
                    ),
                )
              }

              override fun onError(exception: ImageCaptureException) {
                if (!completed.compareAndSet(false, true) || !continuation.isActive) {
                  return
                }
                continuation.resumeWithException(
                    CameraSessionException(
                        "JPEG capture failed (${exception.imageCaptureError}): ${exception.message}",
                        exception,
                    ),
                )
              }
            },
        )
      }
    }

    @OptIn(androidx.camera.core.ExperimentalGetImage::class)
    override suspend fun captureRawToFile(
        outputFile: File,
        rotationDegrees: Int,
        description: String?,
        onShutter: (() -> Unit)?,
    ): SmokeCaptureResult {
      val boundImageCapture =
          imageCapture
              ?: throw CameraSessionException("ImageCapture is not bound for the active session.")
      val startedAtMs = System.currentTimeMillis()
      val cameraId = resolvedCameraId ?: "unknown"
      val shutterDispatched = AtomicBoolean(false)
      val completed = AtomicBoolean(false)

      return suspendCancellableCoroutine { continuation ->
        boundImageCapture.takePicture(
            ioExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
              override fun onCaptureStarted() {
                if (shutterDispatched.compareAndSet(false, true)) {
                  onShutter?.invoke()
                }
              }

              override fun onCaptureSuccess(imageProxy: ImageProxy) {
                try {
                  if (shutterDispatched.compareAndSet(false, true)) {
                    onShutter?.invoke()
                  }
                  if (imageProxy.format != ImageFormat.RAW_SENSOR) {
                    throw CameraSessionException(
                        "Expected RAW_SENSOR frame for DNG capture, got format=${imageProxy.format}.",
                    )
                  }
                  val rawImage =
                      imageProxy.image
                          ?: throw CameraSessionException("RAW ImageProxy had no underlying android.media.Image.")
                  val match =
                      captureResultCache.findMatch(imageProxy.imageInfo.timestamp)
                          ?: throw CameraSessionException(
                              "No Camera2 TotalCaptureResult available for DngCreator.",
                          )
                  val characteristics =
                      resolveCharacteristicsForRawImage(
                          logicalCameraId = cameraId,
                          activePhysicalId = match.activePhysicalCameraId,
                          rawWidth = imageProxy.width,
                          rawHeight = imageProxy.height,
                      )
                  val written =
                      dngFileWriter.writeDng(
                          DngWriteRequest(
                              characteristics = characteristics,
                              captureResult = match.result,
                              image = rawImage,
                              outputFile = outputFile,
                              rotationDegrees = rotationDegrees,
                              description = description,
                          ),
                      )
                  val durationMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                  if (completed.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(
                        SmokeCaptureResult(
                            filePath = written.file.absolutePath,
                            fileSizeBytes = written.fileSizeBytes,
                            width = written.width,
                            height = written.height,
                            captureDurationMs = durationMs,
                            cameraId = cameraId,
                        ),
                    )
                  }
                } catch (t: Throwable) {
                  outputFile.delete()
                  val mapped =
                      if (t is CameraSessionException) t
                      else CameraSessionException("DNG capture failed: ${t.message}", t)
                  if (completed.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resumeWithException(mapped)
                  }
                } finally {
                  imageProxy.close()
                }
              }

              override fun onError(exception: ImageCaptureException) {
                if (!completed.compareAndSet(false, true) || !continuation.isActive) {
                  return
                }
                continuation.resumeWithException(
                    CameraSessionException(
                        "RAW capture failed (${exception.imageCaptureError}): ${exception.message}",
                        exception,
                    ),
                )
              }
            },
        )
      }
    }

    override suspend fun captureRawAndJpegToFiles(
        rawOutputFile: File,
        jpegOutputFile: File,
        onShutter: (() -> Unit)?,
    ): RawJpegCaptureFilesResult {
      val boundImageCapture =
          imageCapture
              ?: throw CameraSessionException("ImageCapture is not bound for the active session.")
      val rawOptions = ImageCapture.OutputFileOptions.Builder(rawOutputFile).build()
      val jpegOptions = ImageCapture.OutputFileOptions.Builder(jpegOutputFile).build()
      val startedAtMs = System.currentTimeMillis()
      val cameraId = resolvedCameraId ?: "unknown"
      val shutterDispatched = AtomicBoolean(false)
      val completed = AtomicBoolean(false)

      return suspendCancellableCoroutine { continuation ->
        boundImageCapture.takePicture(
            rawOptions,
            jpegOptions,
            ioExecutor,
            object : ImageCapture.OnImageSavedCallback {
              override fun onCaptureStarted() {
                if (shutterDispatched.compareAndSet(false, true)) {
                  onShutter?.invoke()
                }
              }

              override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                if (shutterDispatched.compareAndSet(false, true)) {
                  onShutter?.invoke()
                }
                // CameraX simultaneous RAW+JPEG capture dispatches onImageSaved once per format
                // (or from both processing workers); wait until both output files exist and resume once.
                if (rawOutputFile.length() <= 0L || jpegOutputFile.length() <= 0L) {
                  return
                }
                if (!completed.compareAndSet(false, true) || !continuation.isActive) {
                  return
                }
                val durationMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                val jpegBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(jpegOutputFile.absolutePath, jpegBounds)
                val rawDims =
                    runCatching {
                          val exif = androidx.exifinterface.media.ExifInterface(rawOutputFile.absolutePath)
                          exif.getAttributeInt(
                              androidx.exifinterface.media.ExifInterface.TAG_IMAGE_WIDTH,
                              0,
                          ) to
                              exif.getAttributeInt(
                                  androidx.exifinterface.media.ExifInterface.TAG_IMAGE_LENGTH,
                                  0,
                              )
                        }
                        .getOrDefault(0 to 0)
                continuation.resume(
                    RawJpegCaptureFilesResult(
                        rawFilePath = rawOutputFile.absolutePath,
                        rawFileSizeBytes = rawOutputFile.length(),
                        rawWidth = rawDims.first.coerceAtLeast(0),
                        rawHeight = rawDims.second.coerceAtLeast(0),
                        jpegFilePath = jpegOutputFile.absolutePath,
                        jpegFileSizeBytes = jpegOutputFile.length(),
                        jpegWidth = jpegBounds.outWidth.coerceAtLeast(0),
                        jpegHeight = jpegBounds.outHeight.coerceAtLeast(0),
                        captureDurationMs = durationMs,
                        cameraId = cameraId,
                    ),
                )
              }

              override fun onError(exception: ImageCaptureException) {
                if (!completed.compareAndSet(false, true) || !continuation.isActive) {
                  return
                }
                continuation.resumeWithException(
                    CameraSessionException(
                        "JPEG+RAW capture failed (${exception.imageCaptureError}): ${exception.message}",
                        exception,
                    ),
                )
              }
            },
        )
      }
    }

    private fun resolveCharacteristicsForRawImage(
        logicalCameraId: String,
        activePhysicalId: String?,
        rawWidth: Int,
        rawHeight: Int,
    ): CameraCharacteristics {
      val cameraManager =
          appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
              ?: throw CameraSessionException("Android CameraManager service unavailable")
      val candidateIds = buildList {
        if (!activePhysicalId.isNullOrBlank()) add(activePhysicalId)
        add(logicalCameraId)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          runCatching {
            cameraManager.getCameraCharacteristics(logicalCameraId).physicalCameraIds.forEach { add(it) }
          }
        }
      }.distinct()

      for (id in candidateIds) {
        val chars = runCatching { cameraManager.getCameraCharacteristics(id) }.getOrNull() ?: continue
        val activeRect = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
        if (activeRect != null && activeRect.width() == rawWidth && activeRect.height() == rawHeight) {
          return chars
        }
      }
      return cameraManager.getCameraCharacteristics(logicalCameraId)
    }

    override fun startVideoRecording(
        outputFile: File,
        withAudioEnabled: Boolean,
        onEvent: (VideoRecordHardwareEvent) -> Unit,
    ): ActiveVideoRecording {
      val boundVideoCapture =
          videoCapture
              ?: throw CameraSessionException("VideoCapture is not bound for the active session.")
      val outputOptions = FileOutputOptions.Builder(outputFile).build()
      var pending = boundVideoCapture.output.prepareRecording(appContext, outputOptions)
      if (withAudioEnabled &&
          ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
              PackageManager.PERMISSION_GRANTED) {
        pending = pending.withAudioEnabled()
      }

      val recording =
          pending.start(ioExecutor) { recordEvent ->
            val stats = recordEvent.recordingStats
            val durationMs = TimeUnit.NANOSECONDS.toMillis(stats.recordedDurationNanos).coerceAtLeast(0L)
            val bytesWritten = stats.numBytesRecorded.coerceAtLeast(0L)
            when (recordEvent) {
              is VideoRecordEvent.Start ->
                  onEvent(
                      VideoRecordHardwareEvent.Started(
                          elapsedDurationMs = durationMs,
                          bytesWritten = bytesWritten,
                      ),
                  )
              is VideoRecordEvent.Status ->
                  onEvent(
                      VideoRecordHardwareEvent.Status(
                          elapsedDurationMs = durationMs,
                          bytesWritten = bytesWritten,
                      ),
                  )
              is VideoRecordEvent.Pause ->
                  onEvent(
                      VideoRecordHardwareEvent.Paused(
                          elapsedDurationMs = durationMs,
                          bytesWritten = bytesWritten,
                      ),
                  )
              is VideoRecordEvent.Resume ->
                  onEvent(
                      VideoRecordHardwareEvent.Resumed(
                          elapsedDurationMs = durationMs,
                          bytesWritten = bytesWritten,
                      ),
                  )
              is VideoRecordEvent.Finalize -> {
                val hasError = recordEvent.hasError()
                val errCode = recordEvent.error
                val errMsg =
                    recordEvent.cause?.message
                        ?: if (hasError) "Video recording failed (code=$errCode)" else null
                onEvent(
                    VideoRecordHardwareEvent.Finalized(
                        outputFile = outputFile,
                        elapsedDurationMs = durationMs,
                        bytesWritten = bytesWritten,
                        errorCode = errCode,
                        errorMessage = errMsg,
                        hasError = hasError,
                    ),
                )
              }
            }
          }

      return object : ActiveVideoRecording {
        override fun pause() {
          recording.pause()
        }

        override fun resume() {
          recording.resume()
        }

        override fun stop() {
          recording.stop()
        }
      }
    }

    private fun mapZoomState(state: ZoomState): RawZoomState =
        RawZoomState(
            zoomRatio = state.zoomRatio,
            linearZoom = state.linearZoom,
            minZoomRatio = state.minZoomRatio,
            maxZoomRatio = state.maxZoomRatio,
        )

    private suspend fun <T> ListenableFuture<T>.awaitControl(executor: Executor): T =
        suspendCancellableCoroutine { continuation ->
          continuation.invokeOnCancellation { cancel(false) }
          addListener(
              {
                try {
                  continuation.resume(get())
                } catch (t: Throwable) {
                  val root = t.cause ?: t
                  if (root is CameraControl.OperationCanceledException ||
                      root is CancellationException) {
                    continuation.resumeWithException(
                        CameraOperationCancelledException(
                            "Camera control operation cancelled",
                            root,
                        ),
                    )
                  } else {
                    continuation.resumeWithException(
                        CameraSessionException(root.message ?: "Camera control failed", root),
                    )
                  }
                }
              },
              executor,
          )
        }

    private fun mapCameraState(state: CameraState): CameraHardwareStateEvent {
      val stateError = state.error
      if (stateError == null) {
        return CameraHardwareStateEvent(
            isOpen = state.type == CameraState.Type.OPEN,
            isClosed = state.type == CameraState.Type.CLOSED,
        )
      }
      val mappedCode =
          when (stateError.code) {
            CameraState.ERROR_CAMERA_IN_USE -> CameraErrorCode.CAMERA_IN_USE
            CameraState.ERROR_MAX_CAMERAS_IN_USE -> CameraErrorCode.MAX_CAMERAS_IN_USE
            CameraState.ERROR_CAMERA_DISABLED,
            CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED -> CameraErrorCode.CAMERA_DISABLED
            CameraState.ERROR_STREAM_CONFIG -> CameraErrorCode.STREAM_CONFIGURATION
            CameraState.ERROR_OTHER_RECOVERABLE_ERROR -> CameraErrorCode.RECOVERABLE_ERROR
            CameraState.ERROR_CAMERA_FATAL_ERROR -> CameraErrorCode.FATAL_HARDWARE_ERROR
            else -> CameraErrorCode.RECOVERABLE_ERROR
          }
      val recoverable = stateError.type == CameraState.ErrorType.RECOVERABLE
      return CameraHardwareStateEvent(
          isOpen = state.type == CameraState.Type.OPEN,
          isClosed = state.type == CameraState.Type.CLOSED,
          errorCode = mappedCode,
          errorMessage = "CameraState error (${stateError.code})",
          isRecoverableError = recoverable,
      )
    }
  }

  companion object {
    private const val TAG = "ShutterlyCameraBackend"
    private const val SDK_ANDROID_16 = 36
    private val IDENTITY_COLOR_SPACE_TRANSFORM =
        ColorSpaceTransform(
            intArrayOf(
                1, 1, 0, 1, 0, 1,
                0, 1, 1, 1, 0, 1,
                0, 1, 0, 1, 1, 1,
            ),
        )

    private fun extractLiveTelemetry(result: TotalCaptureResult): LiveCaptureTelemetry {
      val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
      val exposureNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
      val focusDiopters = result.get(CaptureResult.LENS_FOCUS_DISTANCE)
      val gains =
          result.get(CaptureResult.COLOR_CORRECTION_GAINS)?.let { vec ->
            RggbGains(
                red = vec.red,
                greenEven = vec.greenEven,
                greenOdd = vec.greenOdd,
                blue = vec.blue,
            )
          }
      val directTemp =
          if (Build.VERSION.SDK_INT >= SDK_ANDROID_16) {
            runCatching { result.get(CaptureResult.COLOR_CORRECTION_COLOR_TEMPERATURE) }
                .getOrNull()
          } else {
            null
          }
      val colorTemp =
          directTemp ?: gains?.let { ColorTemperatureConverter.rggbGainsToKelvin(it) }
      val activePhysicalId =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
              result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID)
            }.getOrNull()
          } else {
            null
          }
      return LiveCaptureTelemetry(
          iso = iso,
          shutterSpeedNs = exposureNs,
          focusDistanceDiopters = focusDiopters,
          colorTemperature = colorTemp,
          rggbGains = gains,
          activePhysicalCameraId = activePhysicalId,
          afState = result.get(CaptureResult.CONTROL_AF_STATE),
          aeState = result.get(CaptureResult.CONTROL_AE_STATE),
          awbState = result.get(CaptureResult.CONTROL_AWB_STATE),
      )
    }
  }
}
