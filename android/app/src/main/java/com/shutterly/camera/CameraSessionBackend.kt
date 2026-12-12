package com.shutterly.camera

import android.content.Context
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraManager
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MeteringPoint
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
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
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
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

/** Callbacks delivered when the host [LifecycleOwner] moves between background and foreground. */
internal interface SessionLifecycleCallbacks {
  fun onForegroundStarted(isResumed: Boolean)

  fun onBackgroundStopped()

  fun onLifecycleDestroyed()
}

/** Handle to an active bound camera session (Preview + ImageCapture + CameraControl). */
internal interface BoundCameraSession {
  val resolvedCameraId: String?

  fun setSurfaceProvider(provider: Preview.SurfaceProvider?)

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

  suspend fun captureJpegToFile(outputFile: File): SmokeCaptureResult

  suspend fun captureJpegToFile(
      outputFile: File,
      onShutter: (() -> Unit)?,
  ): SmokeCaptureResult = captureJpegToFile(outputFile)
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
  ): BoundCameraSession {
    val provider = getOrCreateProvider()
    provider.unbindAll()

    val selector = buildCameraSelector(cameraId, lensFacing)
    val resolutionSelector = buildResolutionSelector(aspectRatio)

    val preview =
        Preview.Builder().setResolutionSelector(resolutionSelector).build().also { useCase ->
          surfaceProvider?.let { useCase.setSurfaceProvider(it) }
        }
    val imageCapture =
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(resolutionSelector)
            .build()

    val camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
    val resolvedId =
        try {
          Camera2CameraInfo.from(camera.cameraInfo).cameraId
        } catch (_: Throwable) {
          cameraId
        }

    return AndroidBoundCameraSession(
        camera = camera,
        preview = preview,
        imageCapture = imageCapture,
        resolvedCameraId = resolvedId,
        ioExecutor = ioExecutor,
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
      private val camera: Camera,
      private val preview: Preview,
      private val imageCapture: ImageCapture,
      override val resolvedCameraId: String?,
      private val ioExecutor: Executor,
  ) : BoundCameraSession {

    override fun setSurfaceProvider(provider: Preview.SurfaceProvider?) {
      preview.setSurfaceProvider(provider)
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
      imageCapture.flashMode = flashMode
    }

    override suspend fun setTorchEnabled(enabled: Boolean) {
      camera.cameraControl.enableTorch(enabled).awaitControl(ioExecutor)
    }

    override fun setTargetRotation(surfaceRotation: Int) {
      imageCapture.targetRotation = surfaceRotation
    }

    override suspend fun captureJpegToFile(outputFile: File): SmokeCaptureResult =
        captureJpegToFile(outputFile, onShutter = null)

    override suspend fun captureJpegToFile(
        outputFile: File,
        onShutter: (() -> Unit)?,
    ): SmokeCaptureResult {
      val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
      val startedAtMs = System.currentTimeMillis()
      val cameraId = resolvedCameraId ?: "unknown"
      val shutterDispatched = AtomicBoolean(false)

      return suspendCancellableCoroutine { continuation ->
        imageCapture.takePicture(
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
}
