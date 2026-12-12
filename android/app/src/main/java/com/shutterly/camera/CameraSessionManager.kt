package com.shutterly.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.common.util.concurrent.ListenableFuture
import com.shutterly.camera.capabilities.AndroidCameraCharacteristicsSource
import com.shutterly.camera.capabilities.AndroidCameraXExtensionProber
import com.shutterly.camera.capabilities.CameraCapabilityInspector
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Current camera session status exposed across the bridge. */
data class CameraPreviewStatus(
    val isPreviewActive: Boolean,
    val activeCameraId: String?,
    val lensFacing: String?,
    val hasAttachedSurface: Boolean,
    val hasBoundImageCapture: Boolean,
)

/** Metadata returned after a single JPEG smoke-test capture succeeds. */
data class SmokeCaptureResult(
    val filePath: String,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val captureDurationMs: Long,
    val cameraId: String,
)

class CameraPermissionException(message: String) : SecurityException(message)

class CameraSessionException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

/**
 * Single process-wide owner of camera hardware access ([CameraManager] and CameraX
 * [ProcessCameraProvider]). All other packages must delegate camera operations here.
 */
class CameraSessionManager private constructor(
    private val appContext: Context,
) {

  private val sessionMutex = Mutex()
  private val ioExecutor: Executor = Executors.newSingleThreadExecutor()

  private var cameraProvider: ProcessCameraProvider? = null
  private var activePreview: Preview? = null
  private var activeImageCapture: ImageCapture? = null
  private var boundCamera: Camera? = null
  private var surfaceProvider: Preview.SurfaceProvider? = null
  private var activeCameraId: String? = null
  private var activeLensFacing: String? = null

  /** Inspects all logical and physical cameras and CameraX vendor extensions. */
  suspend fun inspectCapabilities(): CameraCapabilityMatrixSnapshot =
      withContext(Dispatchers.Default) {
        val cameraManager =
            appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: throw CameraSessionException("Android CameraManager service unavailable")

        val inspector =
            CameraCapabilityInspector(
                characteristicsSource = AndroidCameraCharacteristicsSource(cameraManager),
                extensionProber = AndroidCameraXExtensionProber(appContext, ioExecutor),
            )
        inspector.inspect()
      }

  /** Attaches the active Fabric PreviewView surface provider to any active or future Preview. */
  fun attachPreviewSurface(provider: Preview.SurfaceProvider) {
    surfaceProvider = provider
    activePreview?.setSurfaceProvider(provider)
  }

  /** Detaches a PreviewView surface provider when its native view unmounts. */
  fun detachPreviewSurface(provider: Preview.SurfaceProvider) {
    if (surfaceProvider === provider) {
      surfaceProvider = null
      activePreview?.setSurfaceProvider(null)
    }
  }

  fun hasCameraPermission(): Boolean =
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) ==
          PackageManager.PERMISSION_GRANTED

  fun getStatus(): CameraPreviewStatus =
      CameraPreviewStatus(
          isPreviewActive = boundCamera != null && activePreview != null,
          activeCameraId = activeCameraId,
          lensFacing = activeLensFacing,
          hasAttachedSurface = surfaceProvider != null,
          hasBoundImageCapture = activeImageCapture != null,
      )

  /**
   * Binds CameraX [Preview] and [ImageCapture] to [lifecycleOwner] for the requested [cameraId] or
   * [lensFacing] (`BACK` / `FRONT`).
   */
  @OptIn(ExperimentalCamera2Interop::class)
  suspend fun startPreview(
      lifecycleOwner: LifecycleOwner,
      cameraId: String? = null,
      lensFacing: String = "BACK",
  ): CameraPreviewStatus =
      sessionMutex.withLock {
        if (!hasCameraPermission()) {
          throw CameraPermissionException(
              "CAMERA permission must be granted before starting camera preview.",
          )
        }

        val provider = getOrCreateProvider()
        val normalizedFacing = if (lensFacing.equals("FRONT", ignoreCase = true)) "FRONT" else "BACK"
        val selector = buildCameraSelector(cameraId, normalizedFacing)

        withContext(Dispatchers.Main) {
          provider.unbindAll()

          val preview =
              Preview.Builder().build().also { useCase ->
                surfaceProvider?.let { useCase.setSurfaceProvider(it) }
              }
          val imageCapture =
              ImageCapture.Builder()
                  .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                  .build()

          val camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
          val resolvedCameraId =
              try {
                Camera2CameraInfo.from(camera.cameraInfo).cameraId
              } catch (_: Throwable) {
                cameraId
              }

          activePreview = preview
          activeImageCapture = imageCapture
          boundCamera = camera
          activeCameraId = resolvedCameraId
          activeLensFacing = normalizedFacing

          Log.i(
              TAG,
              "Started CameraX preview: cameraId=$resolvedCameraId lensFacing=$normalizedFacing surfaceAttached=${surfaceProvider != null}",
          )
          getStatus()
        }
      }

  /** Unbinds all CameraX use cases and clears active session state. */
  suspend fun stopPreview(): CameraPreviewStatus =
      sessionMutex.withLock {
        withContext(Dispatchers.Main) {
          cameraProvider?.unbindAll()
          activePreview?.setSurfaceProvider(null)
          activePreview = null
          activeImageCapture = null
          boundCamera = null
          activeCameraId = null
          activeLensFacing = null
          Log.i(TAG, "Stopped CameraX preview")
          getStatus()
        }
      }

  /** Captures a single JPEG photo using the currently bound [ImageCapture] use case. */
  suspend fun captureSmokeJpeg(): SmokeCaptureResult =
      sessionMutex.withLock {
        if (!hasCameraPermission()) {
          throw CameraPermissionException(
              "CAMERA permission must be granted before capturing a photo.",
          )
        }
        val imageCapture =
            activeImageCapture
                ?: throw CameraSessionException(
                    "Camera preview must be active before running smoke JPEG capture.",
                )
        val cameraId = activeCameraId ?: "unknown"

        val outputDir = File(appContext.cacheDir, SMOKE_CAPTURE_DIR).apply { mkdirs() }
        val outputFile = File(outputDir, "shutterly_smoke_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
        val startedAtMs = System.currentTimeMillis()

        suspendCancellableCoroutine { continuation ->
          imageCapture.takePicture(
              outputOptions,
              ioExecutor,
              object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                  val durationMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                  BitmapFactory.decodeFile(outputFile.absolutePath, bounds)
                  val result =
                      SmokeCaptureResult(
                          filePath = outputFile.absolutePath,
                          fileSizeBytes = outputFile.length(),
                          width = bounds.outWidth.coerceAtLeast(0),
                          height = bounds.outHeight.coerceAtLeast(0),
                          captureDurationMs = durationMs,
                          cameraId = cameraId,
                      )
                  Log.i(
                      TAG,
                      "Smoke JPEG saved: path=${result.filePath} ${result.width}x${result.height} bytes=${result.fileSizeBytes} durationMs=${result.captureDurationMs}",
                  )
                  continuation.resume(result)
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
    return if (lensFacing == "FRONT") {
      CameraSelector.DEFAULT_FRONT_CAMERA
    } else {
      CameraSelector.DEFAULT_BACK_CAMERA
    }
  }

  private suspend fun getOrCreateProvider(): ProcessCameraProvider {
    cameraProvider?.let { return it }
    val provider = ProcessCameraProvider.getInstance(appContext).await(ioExecutor)
    cameraProvider = provider
    return provider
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

  companion object {
    private const val TAG = "ShutterlyCameraSession"
    private const val SMOKE_CAPTURE_DIR = "smoke_captures"

    @Volatile private var instance: CameraSessionManager? = null

    fun getInstance(context: Context): CameraSessionManager =
        instance
            ?: synchronized(this) {
              instance ?: CameraSessionManager(context.applicationContext).also { instance = it }
            }
  }
}
