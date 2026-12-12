package com.shutterly.bridge

import android.app.Activity
import androidx.activity.ComponentActivity
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.WritableMap
import com.shutterly.bridge.camera.CameraCapabilityMapper
import com.shutterly.camera.CameraPermissionException
import com.shutterly.camera.CameraPreviewStatus
import com.shutterly.camera.CameraSessionManager
import com.shutterly.camera.SmokeCaptureResult
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NativeCameraModuleTest {

  @Test
  fun `getCameraCapabilities resolves mapped snapshot`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)
    val sessionManager = mockk<CameraSessionManager>()
    val mapper = mockk<CameraCapabilityMapper>()
    val promise = mockk<Promise>(relaxed = true)
    val writableMap = mockk<WritableMap>()

    val snapshot =
        CameraCapabilityMatrixSnapshot(
            generatedAtMs = 1L,
            deviceManufacturer = "samsung",
            deviceModel = "SM-S931B",
            sdkInt = 35,
            logicalCameraIdCount = 2,
            totalEnumeratedCameraCount = 4,
            cameraXAvailable = true,
            cameraXExtensionsAvailable = true,
            cameraXError = null,
            cameras = emptyList(),
        )

    coEvery { sessionManager.inspectCapabilities() } returns snapshot
    every { mapper.toWritableMap(snapshot) } returns writableMap

    val module = NativeCameraModule(reactContext, sessionManager, mapper, dispatcher)
    module.getCameraCapabilities(promise)
    advanceUntilIdle()

    verify(exactly = 1) { promise.resolve(writableMap) }
    module.invalidate()
  }

  @Test
  fun `startPreview rejects when currentActivity is not a LifecycleOwner`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)
    val sessionManager = mockk<CameraSessionManager>()
    val mapper = mockk<CameraCapabilityMapper>()
    val promise = mockk<Promise>(relaxed = true)

    every { reactContext.currentActivity } returns mockk<Activity>()

    val module = NativeCameraModule(reactContext, sessionManager, mapper, dispatcher)
    module.startPreview(null, "BACK", promise)
    advanceUntilIdle()

    verify(exactly = 1) {
      promise.reject(NativeCameraModule.ERROR_NO_LIFECYCLE, any<String>())
    }
    module.invalidate()
  }

  @Test
  fun `startPreview rejects with permission error when CameraPermissionException is thrown`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val reactContext = mockk<ReactApplicationContext>(relaxed = true)
        val sessionManager = mockk<CameraSessionManager>()
        val mapper = mockk<CameraCapabilityMapper>()
        val promise = mockk<Promise>(relaxed = true)
        val activity = mockk<ComponentActivity>(relaxed = true)
        val permissionEx = CameraPermissionException("denied")

        every { reactContext.currentActivity } returns activity
        coEvery { sessionManager.startPreview(any(), any(), any()) } throws permissionEx

        val module = NativeCameraModule(reactContext, sessionManager, mapper, dispatcher)
        module.startPreview("0", "BACK", promise)
        advanceUntilIdle()

        verify(exactly = 1) {
          promise.reject(NativeCameraModule.ERROR_PERMISSION_DENIED, "denied", permissionEx)
        }
        module.invalidate()
      }

  @Test
  fun `startPreview, captureSmokePhoto, and stopPreview resolve mapped results`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)
    val sessionManager = mockk<CameraSessionManager>()
    val mapper = mockk<CameraCapabilityMapper>()
    val promise = mockk<Promise>(relaxed = true)
    val activity = mockk<ComponentActivity>(relaxed = true)
    val previewMap = mockk<WritableMap>()
    val captureMap = mockk<WritableMap>()

    val previewStatus =
        CameraPreviewStatus(
            isPreviewActive = true,
            activeCameraId = "0",
            lensFacing = "BACK",
            hasAttachedSurface = true,
            hasBoundImageCapture = true,
        )
    val captureResult =
        SmokeCaptureResult(
            filePath = "/cache/smoke.jpg",
            fileSizeBytes = 1024L,
            width = 4000,
            height = 3000,
            captureDurationMs = 150L,
            cameraId = "0",
        )

    every { reactContext.currentActivity } returns activity
    coEvery { sessionManager.startPreview(any(), "0", "BACK") } returns previewStatus
    coEvery { sessionManager.stopPreview() } returns previewStatus.copy(isPreviewActive = false)
    coEvery { sessionManager.captureSmokeJpeg() } returns captureResult
    every { mapper.toWritableMap(any<CameraPreviewStatus>()) } returns previewMap
    every { mapper.toWritableMap(captureResult) } returns captureMap

    val module = NativeCameraModule(reactContext, sessionManager, mapper, dispatcher)
    module.startPreview("0", "BACK", promise)
    module.captureSmokePhoto(promise)
    module.stopPreview(promise)
    advanceUntilIdle()

    verify(exactly = 2) { promise.resolve(previewMap) }
    verify(exactly = 1) { promise.resolve(captureMap) }
    module.invalidate()
  }
}
