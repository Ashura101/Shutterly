package com.shutterly.bridge

import android.app.Activity
import androidx.activity.ComponentActivity
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.WritableMap
import com.shutterly.bridge.camera.CameraCapabilityMapper
import com.shutterly.camera.CameraExposureState
import com.shutterly.camera.CameraFlashMode
import com.shutterly.camera.CameraFlashState
import com.shutterly.camera.CameraFocusState
import com.shutterly.camera.CameraFocusStateResult
import com.shutterly.camera.CameraPermissionException
import com.shutterly.camera.CameraPreviewStatus
import com.shutterly.camera.CameraSessionEventListener
import com.shutterly.camera.CameraSessionManager
import com.shutterly.camera.CameraStateChangedEvent
import com.shutterly.camera.CameraZoomState
import com.shutterly.camera.FocusStateChangedEvent
import com.shutterly.camera.SmokeCaptureResult
import com.shutterly.camera.ZoomChangedEvent
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NativeCameraModuleTest {

  @Test
  fun `getCameraCapabilities resolves mapped snapshot`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)
    val sessionManager = createSessionManagerMock()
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
    val sessionManager = createSessionManagerMock()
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
        val sessionManager = createSessionManagerMock()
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
    val sessionManager = createSessionManagerMock()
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

  @Test
  fun `control methods delegate to CameraSessionManager and reject invalid arguments`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)
    val sessionManager = createSessionManagerMock()
    val mapper = mockk<CameraCapabilityMapper>()
    val promise = mockk<Promise>(relaxed = true)
    val zoomMap = mockk<WritableMap>()
    val focusMap = mockk<WritableMap>()
    val evMap = mockk<WritableMap>()
    val flashMap = mockk<WritableMap>()

    val zoomState =
        CameraZoomState(
            cameraId = "0",
            zoomRatio = 3.0f,
            linearZoom = 0.255f,
            minZoomRatio = 0.6f,
            maxZoomRatio = 10.0f,
            isFixedFocus = false,
        )
    val focusState =
        CameraFocusStateResult(
            cameraId = "0",
            state = CameraFocusState.LOCKED,
            normalizedX = 0.5f,
            normalizedY = 0.5f,
            isFixedFocus = false,
            isFocusSuccessful = true,
            aeMetered = true,
        )
    val evState =
        CameraExposureState(
            cameraId = "0",
            exposureCompensationIndex = 5,
            minIndex = -20,
            maxIndex = 20,
            stepEv = 0.1,
            exposureCompensationEv = 0.5,
            isSupported = true,
        )
    val flashState =
        CameraFlashState(
            cameraId = "0",
            requestedMode = CameraFlashMode.TORCH,
            activeMode = CameraFlashMode.TORCH,
            hasFlashUnit = true,
            isTorchEnabled = true,
        )

    coEvery { sessionManager.setZoomRatio(3.0f) } returns zoomState
    coEvery { sessionManager.setLinearZoom(0.5f) } returns zoomState
    coEvery { sessionManager.focusAtPoint(0.5f, 0.5f) } returns focusState
    coEvery { sessionManager.cancelFocusAndMetering() } returns focusState
    coEvery { sessionManager.setExposureCompensationIndex(5) } returns evState
    coEvery { sessionManager.setFlashMode(CameraFlashMode.TORCH) } returns flashState
    every { mapper.toWritableMap(zoomState) } returns zoomMap
    every { mapper.toWritableMap(focusState) } returns focusMap
    every { mapper.toWritableMap(evState) } returns evMap
    every { mapper.toWritableMap(flashState) } returns flashMap

    val module = NativeCameraModule(reactContext, sessionManager, mapper, dispatcher)
    module.setZoomRatio(3.0, promise)
    module.setLinearZoom(0.5, promise)
    module.focusAtPoint(0.5, 0.5, promise)
    module.cancelFocusAndMetering(promise)
    module.setExposureCompensationIndex(5.0, promise)
    module.setFlashMode("torch", promise)
    module.setZoomRatio(Double.NaN, promise)
    module.setFlashMode("INVALID", promise)
    advanceUntilIdle()

    verify(exactly = 2) { promise.resolve(zoomMap) }
    verify(exactly = 2) { promise.resolve(focusMap) }
    verify(exactly = 1) { promise.resolve(evMap) }
    verify(exactly = 1) { promise.resolve(flashMap) }
    verify(exactly = 1) {
      promise.reject(NativeCameraModule.ERROR_INVALID_ARGUMENT, any<String>(), any<Throwable>())
      promise.reject(NativeCameraModule.ERROR_INVALID_ARGUMENT, any<String>())
    }
    module.invalidate()
  }

  @Test
  fun `forwards throttled camera, focus, and zoom events and unsubscribes on invalidate`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val reactContext = mockk<ReactApplicationContext>(relaxed = true)
        val sessionManager = mockk<CameraSessionManager>()
        val mapper = mockk<CameraCapabilityMapper>()
        val eventSink = mockk<CameraBridgeEventSink>(relaxed = true)
        val listenerSlot = slot<CameraSessionEventListener>()
        var unsubscribed = false

        every { sessionManager.addEventListener(capture(listenerSlot)) } returns {
          unsubscribed = true
        }

        val stateMap = mockk<WritableMap>()
        val focusMap = mockk<WritableMap>()
        val zoomMap = mockk<WritableMap>()
        val stateEvent =
            CameraStateChangedEvent(
                sessionState = "PREVIEWING",
                isPreviewActive = true,
                activeCameraId = "0",
                lensFacing = "BACK",
                hasAttachedSurface = true,
                hasBoundImageCapture = true,
                timestampMs = 1L,
            )
        val focusEvent =
            FocusStateChangedEvent(
                cameraId = "0",
                state = "LOCKED",
                normalizedX = 0.5,
                normalizedY = 0.5,
                isFixedFocus = false,
                isFocusSuccessful = true,
                aeMetered = true,
                timestampMs = 2L,
            )
        val zoomEvent =
            ZoomChangedEvent(
                cameraId = "0",
                zoomRatio = 2.0,
                linearZoom = 0.15,
                minZoomRatio = 0.6,
                maxZoomRatio = 10.0,
                isFixedFocus = false,
                timestampMs = 3L,
            )

        every { mapper.toWritableMap(stateEvent) } returns stateMap
        every { mapper.toWritableMap(focusEvent) } returns focusMap
        every { mapper.toWritableMap(zoomEvent) } returns zoomMap

        val module =
            NativeCameraModule(reactContext, sessionManager, mapper, dispatcher, eventSink)
        listenerSlot.captured.onCameraStateChanged(stateEvent)
        listenerSlot.captured.onFocusStateChanged(focusEvent)
        listenerSlot.captured.onZoomChanged(zoomEvent)

        verify(exactly = 1) { eventSink.emitCameraStateChanged(stateMap) }
        verify(exactly = 1) { eventSink.emitFocusStateChanged(focusMap) }
        verify(exactly = 1) { eventSink.emitZoomChanged(zoomMap) }

        module.invalidate()
        assertTrue(unsubscribed)
      }

  private fun createSessionManagerMock(): CameraSessionManager {
    val sessionManager = mockk<CameraSessionManager>()
    every { sessionManager.addEventListener(any()) } returns {}
    return sessionManager
  }
}
