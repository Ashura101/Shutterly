package com.shutterly.camera

import android.content.Context
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraManager
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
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
import java.io.File
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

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

/** Handle to an active bound camera session (Preview + ImageCapture + CameraState observer). */
internal interface BoundCameraSession {
  val resolvedCameraId: String?

  fun setSurfaceProvider(provider: Preview.SurfaceProvider?)

  fun observeCameraState(onEvent: (CameraHardwareStateEvent) -> Unit): () -> Unit

  suspend fun captureJpegToFile(outputFile: File): SmokeCaptureResult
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

    override suspend fun captureJpegToFile(outputFile: File): SmokeCaptureResult {
      val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
      val startedAtMs = System.currentTimeMillis()
      val cameraId = resolvedCameraId ?: "unknown"

      return suspendCancellableCoroutine { continuation ->
        imageCapture.takePicture(
            outputOptions,
            ioExecutor,
            object : ImageCapture.OnImageSavedCallback {
              override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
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
                        "Smoke JPEG capture failed (${exception.imageCaptureError}): ${exception.message}",
                        exception,
                    ),
                )
              }
            },
        )
      }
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
