package com.shutterly.camera

import android.content.Context
import android.graphics.ImageFormat
import android.media.MediaRecorder
import android.view.Surface
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.camera.core.MeteringPoint
import androidx.camera.core.Preview
import androidx.lifecycle.LifecycleOwner
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import com.shutterly.camera.capabilities.CameraDeviceCapability
import com.shutterly.camera.capabilities.CameraExtensionStatus
import com.shutterly.camera.capabilities.FloatRangeInfo
import com.shutterly.camera.capabilities.FormatStreamCapabilities
import com.shutterly.camera.capabilities.IntRangeInfo
import com.shutterly.camera.capabilities.LongRangeInfo
import com.shutterly.camera.capabilities.ManualSensorCapabilities
import com.shutterly.camera.capabilities.SizeInfo
import com.shutterly.camera.capabilities.VideoCapabilitiesSummary
import com.shutterly.media.MediaRepository
import com.shutterly.media.PhotoSaveRequest
import com.shutterly.media.PreservedExifMetadata
import com.shutterly.media.ProPresetCameraSettings
import com.shutterly.media.ProPresetVideoSettings
import com.shutterly.media.SavedPhotoMedia
import com.shutterly.media.SavedVideoMedia
import com.shutterly.media.VideoSaveRequest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CameraSessionManagerTest {

  @Test
  fun `rapid camera switches coalesce to latest request and detach previous state observer`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend, dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        val first = async { manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK") }
        val second =
            async { manager.startPreview(lifecycleOwner, cameraId = "1", lensFacing = "FRONT") }
        val third = async { manager.startPreview(lifecycleOwner, cameraId = "2", lensFacing = "BACK") }

        advanceUntilIdle()
        first.await()
        second.await()
        val finalStatus = third.await()

        assertEquals(1, backend.bindCalls.size)
        assertEquals("2", backend.bindCalls.single().cameraId)
        assertTrue(finalStatus.isPreviewActive)
        assertEquals("2", finalStatus.activeCameraId)
        assertEquals("PREVIEWING", finalStatus.sessionState)
        assertEquals(1, backend.activeSessions.last().observerAttachCount)
      }

  @Test
  fun `recoverable CameraState error transitions through Recovering to Previewing`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher, recoveryDelaysMs = listOf(10L, 20L))
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()
    assertTrue(manager.sessionState.value is CameraSessionState.Previewing)

    val initialSession = backend.activeSessions.single()
    initialSession.emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = false,
            errorCode = CameraErrorCode.CAMERA_IN_USE,
            errorMessage = "In use",
            isRecoverableError = true,
        ),
    )

    val recovering = manager.sessionState.value
    assertTrue(recovering is CameraSessionState.Recovering)
    assertEquals(1, (recovering as CameraSessionState.Recovering).attempt)

    advanceUntilIdle()
    assertEquals(2, backend.bindCalls.size)
    assertEquals(1, initialSession.observerDetachCount)
    assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
  }

  @Test
  fun `critical CameraState error and exhausted recovery move to Error state`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher, recoveryDelaysMs = listOf(10L))
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()

    // Non-recoverable fatal error goes straight to Error without rebinding
    backend.activeSessions.last().emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = true,
            errorCode = CameraErrorCode.FATAL_HARDWARE_ERROR,
            errorMessage = "Hardware fault",
            isRecoverableError = false,
        ),
    )
    advanceUntilIdle()

    val fatalError = manager.sessionState.value as CameraSessionState.Error
    assertEquals(CameraErrorCode.FATAL_HARDWARE_ERROR, fatalError.code)
    assertFalse(fatalError.recoverable)
    assertEquals(1, backend.bindCalls.size)

    // Restart and test exhausted recoverable retries
    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()
    backend.failNextBinds = 2
    backend.activeSessions.last().emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = false,
            errorCode = CameraErrorCode.CAMERA_IN_USE,
            errorMessage = "Busy",
            isRecoverableError = true,
        ),
    )
    advanceUntilIdle()

    val exhausted = manager.sessionState.value as CameraSessionState.Error
    assertEquals(CameraErrorCode.RECOVERY_EXHAUSTED, exhausted.code)
    assertFalse(exhausted.recoverable)
  }

  @Test
  fun `background stop pauses recovery and foreground resume restores preview`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher, recoveryDelaysMs = listOf(10L, 20L))
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()
    assertEquals(1, backend.bindCalls.size)

    // Move to background and report recoverable preemption while backgrounded
    backend.isStarted = false
    backend.lifecycleCallbacks!!.onBackgroundStopped()
    backend.activeSessions.last().emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = true,
            errorCode = CameraErrorCode.CAMERA_IN_USE,
            errorMessage = "Preempted in background",
            isRecoverableError = true,
        ),
    )
    advanceUntilIdle()

    // Must not attempt rebind while in background
    assertEquals(1, backend.bindCalls.size)
    assertTrue(manager.sessionState.value is CameraSessionState.Recovering)

    // Return to foreground -> triggers automatic recovery rebind
    backend.isStarted = true
    backend.lifecycleCallbacks!!.onForegroundStarted(isResumed = true)
    advanceUntilIdle()

    assertEquals(2, backend.bindCalls.size)
    assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
  }

  @Test
  fun `stopPreview cancels recovery and transitions to Idle`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher, recoveryDelaysMs = listOf(500L))
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()

    backend.activeSessions.last().emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = false,
            errorCode = CameraErrorCode.RECOVERABLE_ERROR,
            errorMessage = "Transient",
            isRecoverableError = true,
        ),
    )
    assertTrue(manager.sessionState.value is CameraSessionState.Recovering)

    val stoppedStatus = manager.stopPreview()
    advanceUntilIdle()

    assertEquals(CameraSessionState.Idle, manager.sessionState.value)
    assertFalse(stoppedStatus.isPreviewActive)
    assertEquals("IDLE", stoppedStatus.sessionState)
    assertEquals(1, backend.bindCalls.size)
    assertTrue(backend.unbindCount >= 1)
  }

  @Test
  fun `captureSmokeJpeg transitions Capturing to Previewing and returns metadata`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher)
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()

    val result = manager.captureSmokeJpeg()
    assertEquals("0", result.cameraId)
    assertEquals(4080, result.width)
    assertEquals(3060, result.height)
    assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
  }

  @Test
  fun `setZoomRatio and setLinearZoom clamp to hardware range and update fixed-focus status`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend, dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.inspectCapabilities(forceRefresh = true)
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        val clampedLow = manager.setZoomRatio(0.1f)
        assertEquals(0.6f, clampedLow.zoomRatio, 0.001f)
        assertEquals(0.0f, clampedLow.linearZoom, 0.001f)
        assertTrue(clampedLow.isFixedFocus)

        val clampedHigh = manager.setZoomRatio(50.0f)
        assertEquals(10.0f, clampedHigh.zoomRatio, 0.001f)
        assertEquals(1.0f, clampedHigh.linearZoom, 0.001f)
        assertFalse(clampedHigh.isFixedFocus)

        val linearMid = manager.setLinearZoom(1.5f)
        assertEquals(10.0f, linearMid.zoomRatio, 0.001f)
        assertEquals(1.0f, linearMid.linearZoom, 0.001f)

        val linearZero = manager.setLinearZoom(-0.5f)
        assertEquals(0.6f, linearZero.zoomRatio, 0.001f)
        assertEquals(0.0f, linearZero.linearZoom, 0.001f)
        assertTrue(linearZero.isFixedFocus)
      }

  @Test
  fun `focusAtPoint uses PreviewMeteringPointSource and emits focus states on AF vs fixed-focus`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend, dispatcher, eventThrottleMs = 0L)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)
        val focusEvents = mutableListOf<FocusStateChangedEvent>()
        var requestedCoords: Pair<Float, Float>? = null

        manager.addEventListener(
            object : CameraSessionEventListener {
              override fun onFocusStateChanged(event: FocusStateChangedEvent) {
                focusEvents.add(event)
              }
            },
        )
        manager.attachMeteringPointSource { x, y ->
          requestedCoords = x to y
          mockk<MeteringPoint>(relaxed = true)
        }

        manager.inspectCapabilities(forceRefresh = true)
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        // AF on back wide (1.0x)
        val afResult = manager.focusAtPoint(1.4f, -0.2f)
        assertEquals(1.0f, requestedCoords?.first ?: -1f, 0.001f)
        assertEquals(0.0f, requestedCoords?.second ?: -1f, 0.001f)
        assertEquals(CameraFocusState.LOCKED, afResult.state)
        assertEquals(true, afResult.isFocusSuccessful)
        assertFalse(afResult.isFixedFocus)
        assertEquals(listOf("FOCUSING", "LOCKED"), focusEvents.map { it.state })

        val cancelResult = manager.cancelFocusAndMetering()
        assertEquals(CameraFocusState.IDLE, cancelResult.state)
        assertEquals(1, backend.activeSessions.last().cancelFocusCount)

        // Fixed-focus on ultrawide cameraId=2: skips FLAG_AF and falls back gracefully
        focusEvents.clear()
        manager.startPreview(lifecycleOwner, cameraId = "2", lensFacing = "BACK")
        advanceUntilIdle()
        val session2 = backend.activeSessions.last()
        val fixedResult = manager.focusAtPoint(0.5f, 0.5f)
        assertEquals(CameraFocusState.FIXED_FOCUS, fixedResult.state)
        assertTrue(fixedResult.isFixedFocus)
        assertEquals(false, fixedResult.isFocusSuccessful)
        assertTrue(fixedResult.aeMetered)
        assertEquals(listOf(FocusMeteringAction.FLAG_AE), session2.focusFlagsHistory)
        assertEquals(listOf("FIXED_FOCUS"), focusEvents.map { it.state })

        // Fixed-focus when AE metering is also unsupported -> graceful no-op
        session2.focusMeteringSupported = false
        val unsupportedAe = manager.focusAtPoint(0.25f, 0.75f)
        assertEquals(CameraFocusState.FIXED_FOCUS, unsupportedAe.state)
        assertFalse(unsupportedAe.aeMetered)
      }

  @Test
  fun `setExposureCompensationIndex and setFlashMode clamp and degrade gracefully`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher)
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.inspectCapabilities(forceRefresh = true)
    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()

    val evMin = manager.setExposureCompensationIndex(-99)
    assertTrue(evMin.isSupported)
    assertEquals(-20, evMin.exposureCompensationIndex)
    assertEquals(-2.0, evMin.exposureCompensationEv, 0.001)

    val evMax = manager.setExposureCompensationIndex(99)
    assertEquals(20, evMax.exposureCompensationIndex)
    assertEquals(2.0, evMax.exposureCompensationEv, 0.001)

    val sessionBack = backend.activeSessions.last()
    val flashAuto = manager.setFlashMode(CameraFlashMode.AUTO)
    assertEquals(CameraFlashMode.AUTO, flashAuto.activeMode)
    assertFalse(flashAuto.isTorchEnabled)
    assertEquals(ImageCapture.FLASH_MODE_AUTO, sessionBack.lastImageCaptureFlashMode)

    val flashOn = manager.setFlashMode(CameraFlashMode.ON)
    assertEquals(CameraFlashMode.ON, flashOn.activeMode)
    assertEquals(ImageCapture.FLASH_MODE_ON, sessionBack.lastImageCaptureFlashMode)

    val torch = manager.setFlashMode(CameraFlashMode.TORCH)
    assertEquals(CameraFlashMode.TORCH, torch.activeMode)
    assertTrue(torch.isTorchEnabled)
    assertTrue(sessionBack.torchEnabled)
    assertEquals(ImageCapture.FLASH_MODE_OFF, sessionBack.lastImageCaptureFlashMode)

    val flashOff = manager.setFlashMode(CameraFlashMode.OFF)
    assertEquals(CameraFlashMode.OFF, flashOff.activeMode)
    assertFalse(flashOff.isTorchEnabled)
    assertFalse(sessionBack.torchEnabled)

    // Switch to front camera (no flash unit) -> torch request gracefully degrades to OFF
    manager.startPreview(lifecycleOwner, cameraId = "1", lensFacing = "FRONT")
    advanceUntilIdle()
    val sessionFront = backend.activeSessions.last()
    sessionFront.hasFlash = false
    val frontTorch = manager.setFlashMode(CameraFlashMode.TORCH)
    assertFalse(frontTorch.hasFlashUnit)
    assertEquals(CameraFlashMode.OFF, frontTorch.activeMode)
    assertFalse(frontTorch.isTorchEnabled)
    assertEquals(ImageCapture.FLASH_MODE_OFF, sessionFront.lastImageCaptureFlashMode)
  }

  @Test
  fun `rapid zoom and state updates emit throttled native events without losing final state`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend, dispatcher, eventThrottleMs = 50L)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)
        val stateEvents = mutableListOf<CameraStateChangedEvent>()
        val zoomEvents = mutableListOf<ZoomChangedEvent>()

        val unsubscribe =
            manager.addEventListener(
                object : CameraSessionEventListener {
                  override fun onCameraStateChanged(event: CameraStateChangedEvent) {
                    stateEvents.add(event)
                  }

                  override fun onZoomChanged(event: ZoomChangedEvent) {
                    zoomEvents.add(event)
                  }
                },
            )

        manager.inspectCapabilities(forceRefresh = true)
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        assertTrue(stateEvents.isNotEmpty())
        assertEquals("PREVIEWING", stateEvents.last().sessionState)
        assertTrue(stateEvents.last().isPreviewActive)

        // Rapid zoom burst within 50ms window -> leading + trailing coalesced
        manager.setZoomRatio(1.2f)
        advanceTimeBy(10L)
        manager.setZoomRatio(1.5f)
        advanceTimeBy(10L)
        manager.setZoomRatio(2.8f)

        assertEquals(1, zoomEvents.size)
        assertEquals(1.2, zoomEvents.first().zoomRatio, 0.001)

        advanceUntilIdle()
        assertEquals(2, zoomEvents.size)
        assertEquals(2.8, zoomEvents.last().zoomRatio, 0.001)

        unsubscribe()
        manager.setZoomRatio(3.0f)
        advanceUntilIdle()
        assertEquals(2, zoomEvents.size)
      }

  @Test
  fun `capturePhoto applies rotation, aspect crop, flash, shutter callback, and saves via MediaRepository`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val mediaRepo = FakeMediaRepository()
        val cropper = FakeJpegAspectCropper()
        val manager =
            createManager(
                backend = backend,
                dispatcher = dispatcher,
                mediaRepository = mediaRepo,
                jpegCropper = cropper,
            )
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)
        val shutterEvents = mutableListOf<ShutterEvent>()
        var callbackCount = 0

        manager.addEventListener(
            object : CameraSessionEventListener {
              override fun onShutter(event: ShutterEvent) {
                shutterEvents.add(event)
              }
            },
        )

        manager.inspectCapabilities(forceRefresh = true)
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        val result =
            manager.capturePhoto(
                options =
                    CapturePhotoOptions(
                        aspectRatio = "1:1",
                        flashMode = CameraFlashMode.ON,
                        rotationDegrees = 90,
                    ),
                onShutter = { callbackCount += 1 },
            )

        val session = backend.activeSessions.last()
        assertEquals(Surface.ROTATION_90, session.lastTargetRotation)
        assertEquals(ImageCapture.FLASH_MODE_ON, session.lastImageCaptureFlashMode)
        assertEquals(1, callbackCount)
        assertEquals(1, shutterEvents.size)
        assertEquals("1:1", shutterEvents.single().aspectRatio)
        assertEquals("ON", shutterEvents.single().flashMode)

        assertEquals("1:1", cropper.requestedAspectRatios.single())
        assertEquals(1, mediaRepo.savedRequests.size)
        val savedRequest = mediaRepo.savedRequests.single()
        assertEquals(3060, savedRequest.width)
        assertEquals(3060, savedRequest.height)
        assertEquals(6, savedRequest.fallbackExif?.orientation)
        assertEquals(5.4f, savedRequest.fallbackExif?.focalLengthMm ?: -1f, 0.01f)
        assertEquals(1.8f, savedRequest.fallbackExif?.apertureFNumber ?: -1f, 0.01f)
        assertFalse(savedRequest.sourceFile.exists())

        assertEquals("content://media/external/images/media/101", result.mediaUri)
        assertEquals("file:///cache/thumbnails/SHT_101_thumb.jpg", result.thumbnailUri)
        assertEquals(3060, result.width)
        assertEquals(3060, result.height)
        assertEquals("1:1", result.aspectRatio)
        assertEquals(CameraFlashMode.ON, result.flashMode)
        assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
      }

  @Test
  fun `setAspectRatio skips rebind for 1 to 1 and preserves controls when rebinding to 16 to 9`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend, dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.inspectCapabilities(forceRefresh = true)
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()
        assertEquals(1, backend.bindCalls.size)

        manager.setZoomRatio(2.5f)
        manager.setExposureCompensationIndex(4)
        manager.setFlashMode(CameraFlashMode.AUTO)

        // 4:3 -> 1:1 uses the same CameraX RATIO_4_3 stream (no rebind)
        manager.setAspectRatio("1:1")
        assertEquals(1, backend.bindCalls.size)

        // 1:1 -> 16:9 rebinds CameraX with 16:9 and restores zoom, EV, and flash
        manager.setAspectRatio("16:9")
        advanceUntilIdle()
        assertEquals(2, backend.bindCalls.size)
        assertEquals("16:9", backend.bindCalls.last().aspectRatio)
        val reboundSession = backend.activeSessions.last()
        assertEquals(2.5f, reboundSession.getCurrentZoomState().zoomRatio, 0.01f)
        assertEquals(4, reboundSession.getExposureCapability().currentIndex)
        assertEquals(ImageCapture.FLASH_MODE_AUTO, reboundSession.lastImageCaptureFlashMode)
      }

  @Test
  fun `bindWithStreamFallback chooses simultaneous, image-only, or video-only use cases`() {
    val both =
        bindWithStreamFallback(
            preferVideoOnFallback = false,
            bindBoth = { "BOTH" },
            bindImageOnly = { "IMAGE" },
            bindVideoOnly = { "VIDEO" },
        )
    assertEquals("BOTH", both.camera)
    assertTrue(both.hasBoundImageCapture)
    assertTrue(both.hasBoundVideoCapture)

    val imageFallback =
        bindWithStreamFallback(
            preferVideoOnFallback = false,
            bindBoth = { throw IllegalArgumentException("Unsupported stream combo") },
            bindImageOnly = { "IMAGE" },
            bindVideoOnly = { "VIDEO" },
        )
    assertEquals("IMAGE", imageFallback.camera)
    assertTrue(imageFallback.hasBoundImageCapture)
    assertFalse(imageFallback.hasBoundVideoCapture)

    val videoFallback =
        bindWithStreamFallback(
            preferVideoOnFallback = true,
            bindBoth = { throw IllegalArgumentException("Unsupported stream combo") },
            bindImageOnly = { "IMAGE" },
            bindVideoOnly = { "VIDEO" },
        )
    assertEquals("VIDEO", videoFallback.camera)
    assertFalse(videoFallback.hasBoundImageCapture)
    assertTrue(videoFallback.hasBoundVideoCapture)
  }

  @Test
  fun `startRecording, pauseRecording, resumeRecording, and stopRecording emit telemetry and save MP4`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val mediaRepo = FakeMediaRepository()
        val manager =
            createManager(
                backend = backend,
                dispatcher = dispatcher,
                eventThrottleMs = 50L,
                mediaRepository = mediaRepo,
                audioPermissionGranted = true,
            )
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)
        val videoEvents = mutableListOf<VideoRecordingEvent>()
        val sessionStates = mutableListOf<CameraStateChangedEvent>()
        manager.addEventListener(
            object : CameraSessionEventListener {
              override fun onVideoRecordingEvent(event: VideoRecordingEvent) {
                videoEvents.add(event)
              }

              override fun onCameraStateChanged(event: CameraStateChangedEvent) {
                sessionStates.add(event)
              }
            },
        )

        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()
        val session = backend.activeSessions.single()

        val initialStatus =
            manager.startRecording(StartVideoRecordingOptions(enableAudio = true, rotationDegrees = 90))
        assertEquals(CameraVideoRecordingState.STARTING, initialStatus.state)
        assertTrue(initialStatus.isRecording)
        assertFalse(initialStatus.isPaused)
        assertTrue(initialStatus.hasAudio)
        assertTrue(initialStatus.audioPermissionGranted)
        assertFalse(initialStatus.mutedFallback)
        assertEquals(Surface.ROTATION_90, session.lastVideoTargetRotation)
        assertTrue(session.lastWithAudioEnabled == true)
        assertTrue(manager.sessionState.value is CameraSessionState.Recording)

        // Emit hardware Start and throttled Status updates
        session.emitVideoEvent(VideoRecordHardwareEvent.Started(elapsedDurationMs = 0L, bytesWritten = 0L))
        session.emitVideoEvent(
            VideoRecordHardwareEvent.Status(elapsedDurationMs = 100L, bytesWritten = 40_000L),
        )
        dispatcher.scheduler.advanceTimeBy(20L)
        session.emitVideoEvent(
            VideoRecordHardwareEvent.Status(elapsedDurationMs = 120L, bytesWritten = 48_000L),
        )
        dispatcher.scheduler.advanceTimeBy(60L)
        session.emitVideoEvent(
            VideoRecordHardwareEvent.Status(elapsedDurationMs = 200L, bytesWritten = 80_000L),
        )

        val paused = manager.pauseRecording()
        assertEquals(CameraVideoRecordingState.PAUSED, paused.state)
        assertTrue(paused.isPaused)
        assertEquals(CameraSessionState.Recording("0", "BACK", isPaused = true), manager.sessionState.value)
        assertTrue(session.lastVideoRecordingPaused)

        val resumed = manager.resumeRecording()
        assertEquals(CameraVideoRecordingState.RECORDING, resumed.state)
        assertFalse(resumed.isPaused)
        assertEquals(CameraSessionState.Recording("0", "BACK", isPaused = false), manager.sessionState.value)
        assertFalse(session.lastVideoRecordingPaused)

        val stopDeferred = async { manager.stopRecording() }
        advanceUntilIdle()
        assertTrue(session.lastVideoRecordingStopped)

        val stagingFile = session.lastVideoOutputFile!!
        stagingFile.writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
        session.emitVideoEvent(
            VideoRecordHardwareEvent.Finalized(
                outputFile = stagingFile,
                elapsedDurationMs = 2500L,
                bytesWritten = 1_024_000L,
            ),
        )
        advanceUntilIdle()

        val result = stopDeferred.await()
        assertEquals("content://media/external/video/media/202", result.mediaUri)
        assertEquals("file:///cache/thumbnails/SHT_VID_202_thumb.jpg", result.thumbnailUri)
        assertEquals("Movies/Shutterly", result.relativePath)
        assertEquals(2500L, result.durationMs)
        assertTrue(result.hasAudio)
        assertFalse(result.mutedFallback)
        assertEquals(1, mediaRepo.savedVideoRequests.size)
        assertFalse(stagingFile.exists())
        assertTrue(manager.sessionState.value is CameraSessionState.Previewing)

        assertTrue(videoEvents.any { it.state == CameraVideoRecordingState.STARTING })
        assertTrue(videoEvents.any { it.state == CameraVideoRecordingState.RECORDING && it.elapsedDurationMs == 200L })
        assertTrue(videoEvents.any { it.state == CameraVideoRecordingState.PAUSED })
        assertTrue(videoEvents.any { it.state == CameraVideoRecordingState.FINALIZING })
        val finalizedEvent = videoEvents.last()
        assertEquals(CameraVideoRecordingState.FINALIZED, finalizedEvent.state)
        assertEquals("content://media/external/video/media/202", finalizedEvent.outputUri)
        assertEquals("file:///cache/thumbnails/SHT_VID_202_thumb.jpg", finalizedEvent.thumbnailUri)
        assertTrue(sessionStates.any { it.sessionState == "RECORDING" })
      }

  @Test
  fun `startRecording falls back gracefully to silent video when RECORD_AUDIO is denied`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager =
            createManager(
                backend = backend,
                dispatcher = dispatcher,
                audioPermissionGranted = false,
            )
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()
        val session = backend.activeSessions.single()

        val status = manager.startRecording(StartVideoRecordingOptions(enableAudio = true))
        assertFalse(status.hasAudio)
        assertFalse(status.audioPermissionGranted)
        assertTrue(status.mutedFallback)
        assertEquals(false, session.lastWithAudioEnabled)

        val stopDeferred = async { manager.stopRecording() }
        advanceUntilIdle()
        val stagingFile = session.lastVideoOutputFile!!
        stagingFile.writeBytes(byteArrayOf(0x01, 0x02, 0x03))
        session.emitVideoEvent(
            VideoRecordHardwareEvent.Finalized(
                outputFile = stagingFile,
                elapsedDurationMs = 1000L,
                bytesWritten = 500_000L,
            ),
        )
        advanceUntilIdle()

        val result = stopDeferred.await()
        assertFalse(result.hasAudio)
        assertFalse(result.audioPermissionGranted)
        assertTrue(result.mutedFallback)
      }

  @Test
  fun `startRecording rebinds to video-only when simultaneous ImageCapture + VideoCapture bind is unsupported`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend(canBindSimultaneously = false)
        val manager = createManager(backend = backend, dispatcher = dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        val previewStatus = manager.startPreview(lifecycleOwner, cameraId = "2", lensFacing = "BACK")
        advanceUntilIdle()
        assertTrue(previewStatus.hasBoundImageCapture)
        assertFalse(previewStatus.hasBoundVideoCapture)

        manager.setZoomRatio(2.0f)
        manager.setExposureCompensationIndex(3)

        val recStatus = manager.startRecording(StartVideoRecordingOptions(enableAudio = false))
        assertEquals(2, backend.bindCalls.size)
        assertTrue(backend.bindCalls.last().preferVideoOnFallback)
        assertTrue(recStatus.isRecording)

        val videoSession = backend.activeSessions.last()
        assertFalse(videoSession.hasBoundImageCapture)
        assertTrue(videoSession.hasBoundVideoCapture)
        assertEquals(2.0f, videoSession.getCurrentZoomState().zoomRatio, 0.01f)
        assertEquals(3, videoSession.getExposureCapability().currentIndex)

        val stopDeferred = async { manager.stopRecording() }
        advanceUntilIdle()
        val stagingFile = videoSession.lastVideoOutputFile!!
        stagingFile.writeBytes(byteArrayOf(0x01, 0x02))
        videoSession.emitVideoEvent(
            VideoRecordHardwareEvent.Finalized(
                outputFile = stagingFile,
                elapsedDurationMs = 800L,
                bytesWritten = 120_000L,
            ),
        )
        advanceUntilIdle()
        stopDeferred.await()

        // Subsequent capturePhoto automatically rebinds back to ImageCapture
        val photo = manager.capturePhoto()
        assertEquals(3, backend.bindCalls.size)
        assertFalse(backend.bindCalls.last().preferVideoOnFallback)
        assertEquals("content://media/external/images/media/101", photo.mediaUri)
      }

  @Test
  fun `video finalize error emits ERROR telemetry, cleans staging file, and restores Previewing`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend = backend, dispatcher = dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)
        val videoEvents = mutableListOf<VideoRecordingEvent>()
        manager.addEventListener(
            object : CameraSessionEventListener {
              override fun onVideoRecordingEvent(event: VideoRecordingEvent) {
                videoEvents.add(event)
              }
            },
        )

        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()
        val session = backend.activeSessions.single()

        manager.startRecording()
        val stagingFile = session.lastVideoOutputFile!!
        stagingFile.writeBytes(byteArrayOf(0x01))

        val stopDeferred = async {
          runCatching { manager.stopRecording() }
        }
        advanceUntilIdle()
        session.emitVideoEvent(
            VideoRecordHardwareEvent.Finalized(
                outputFile = stagingFile,
                elapsedDurationMs = 500L,
                bytesWritten = 0L,
                errorCode = 8,
                errorMessage = "No valid data recorded",
                hasError = true,
            ),
        )
        advanceUntilIdle()

        val outcome = stopDeferred.await()
        assertTrue(outcome.isFailure)
        assertFalse(stagingFile.exists())
        assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
        val errorEvent = videoEvents.last()
        assertEquals(CameraVideoRecordingState.ERROR, errorEvent.state)
        assertEquals("ERROR_NO_VALID_DATA", errorEvent.errorCode)
        assertEquals("No valid data recorded", errorEvent.errorMessage)
      }

  @Test
  fun `setProControls applies clamped Camera2 requests, guards fixed-focus, and supports independent AF-L and AE-L`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend, dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)
        val telemetryEvents = mutableListOf<ProTelemetryEvent>()
        manager.addEventListener(
            object : CameraSessionEventListener {
              override fun onProTelemetryChanged(event: ProTelemetryEvent) {
                telemetryEvents.add(event)
              }
            },
        )

        manager.inspectCapabilities(forceRefresh = true)
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        val session = backend.activeSessions.single()
        session.emitTelemetry(
            LiveCaptureTelemetry(
                iso = 125,
                shutterSpeedNs = 8_000_000L,
                focusDistanceDiopters = 1.2f,
                colorTemperature = 5300,
                activePhysicalCameraId = "5",
            ),
        )
        advanceUntilIdle()

        val applied =
            manager.setProControls(
                ProControlsPatch(
                    manualIso = 6400, // clamped to 3200
                    manualShutterSpeedNs = 500_000_000L, // clamped to 149_993_768
                    manualFocusDistanceDiopters = 15.0f, // clamped to 10.0
                    wbMode = CameraWhiteBalanceMode.MANUAL,
                    colorTemperatureKelvin = 5600,
                ),
            )
        assertEquals(3200, applied.manualIso)
        assertEquals(149_993_768L, applied.manualShutterSpeedNs)
        assertEquals(10.0f, applied.manualFocusDistanceDiopters!!, 0.001f)
        assertEquals(CameraWhiteBalanceMode.MANUAL, applied.wbMode)
        assertEquals(5600, applied.colorTemperatureKelvin)
        assertEquals(1, session.appliedRequests.size)
        assertTrue(session.appliedRequests.last().aeModeOff)
        assertTrue(session.appliedRequests.last().afModeOff)
        assertTrue(session.appliedRequests.last().useColorTemperatureCct)

        // Independent AF-L and AE-L in AUTO exposure/focus mode
        manager.resetProControls()
        val locked =
            manager.setProControls(
                ProControlsPatch(
                    afLocked = true,
                    aeLocked = true,
                ),
            )
        assertTrue(locked.afLocked)
        assertTrue(locked.aeLocked)
        assertTrue(session.appliedRequests.last().afModeOff)
        assertEquals(true, session.appliedRequests.last().aeLock)

        // Tap-to-focus while AF-L is active meters AE only if AE isn't locked; when AE is locked, skips both
        val tapResult = manager.focusAtPoint(0.5f, 0.5f)
        assertEquals(CameraFocusState.LOCKED, tapResult.state)
        assertFalse(tapResult.aeMetered)

        // Zooming below 1.0x onto fixed-focus ultrawide sub-camera guards manual focus & AF-L
        manager.setProControls(ProControlsPatch(manualFocusDistanceDiopters = 3.0f, afLocked = true))
        manager.setZoomRatio(0.6f)
        advanceUntilIdle()
        val ultrawidePro = manager.getProControlState()
        assertTrue(ultrawidePro.isFixedFocus)
        assertEquals(ProControlMode.AUTO, ultrawidePro.focusMode)
        assertFalse(ultrawidePro.afLocked)
        assertTrue(telemetryEvents.any { it.activePhysicalCameraId == "2" && it.isFixedFocus })
      }

  @Test
  fun `selectManualLens switches listed cameras and attributes 1x and 3x physical metadata in EXIF`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val mediaRepo = FakeMediaRepository()
        val manager = createManager(backend, dispatcher, mediaRepository = mediaRepo)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.inspectCapabilities(forceRefresh = true)

        // Select 3x tele via physical sub-camera ID "6" -> binds logical "0" at 3.0x
        val teleStatus =
            manager.selectManualLens(lifecycleOwner, ManualLensOptions(cameraId = "6"))
        advanceUntilIdle()
        assertEquals("0", teleStatus.activeCameraId)

        val teleCapture = manager.capturePhoto()
        assertEquals(7.0, teleCapture.exif.focalLengthMm!!, 0.01)
        assertEquals(2.4, teleCapture.exif.apertureFNumber!!, 0.01)
        assertEquals("Shutterly Camera 0/6 (7.0mm)", teleCapture.exif.lensModel)

        // Switch directly to listed ultrawide "2" -> fixed-focus guarded
        val uwStatus =
            manager.selectManualLens(lifecycleOwner, ManualLensOptions(cameraId = "2"))
        advanceUntilIdle()
        assertEquals("2", uwStatus.activeCameraId)
        assertTrue(manager.getProControlState().isFixedFocus)

        // Switch to front secondary "3"
        val frontSecondary =
            manager.selectManualLens(lifecycleOwner, ManualLensOptions(cameraId = "3"))
        advanceUntilIdle()
        assertEquals("3", frontSecondary.activeCameraId)
        assertEquals("FRONT", frontSecondary.lensFacing)
      }

  @Test
  fun `Pro Photo, RAW, JPEG+RAW, and resolution modes unbind VideoCapture for full-res stills`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend, dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.inspectCapabilities(forceRefresh = true)
        val initialStatus = manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()
        assertTrue(initialStatus.hasBoundVideoCapture)
        assertFalse(initialStatus.isFullResStillMode)

        // Enabling Pro Photo mode unbinds VideoCapture
        val proCfg = manager.setStillCaptureConfig(StillCaptureConfigPatch(proPhotoMode = true))
        advanceUntilIdle()
        assertTrue(proCfg.requiresFullResStillBinding)
        assertFalse(manager.getStatus().hasBoundVideoCapture)
        assertTrue(manager.getStatus().isFullResStillMode)
        assertEquals(StreamBindingMode.STILL_FULL_RES, backend.bindCalls.last().streamBindingMode)

        // Switching to RAW keeps VideoCapture unbound and binds OUTPUT_FORMAT_RAW
        manager.setStillCaptureConfig(StillCaptureConfigPatch(format = StillCaptureFormat.RAW))
        advanceUntilIdle()
        assertFalse(manager.getStatus().hasBoundVideoCapture)
        assertEquals(StillCaptureFormat.RAW, backend.bindCalls.last().stillOutputFormat)

        // Returning to standard Photo JPEG re-enables simultaneous VideoCapture
        manager.setStillCaptureConfig(
            StillCaptureConfigPatch(
                format = StillCaptureFormat.JPEG,
                proPhotoMode = false,
                fullResolution = false,
                clearTargetResolution = true,
            ),
        )
        advanceUntilIdle()
        assertTrue(manager.getStatus().hasBoundVideoCapture)
        assertEquals(StreamBindingMode.PHOTO_AND_VIDEO, backend.bindCalls.last().streamBindingMode)
      }

  @Test
  fun `capturePhoto supports RAW DNG and paired JPEG+RAW with shared captureGroupId and unified thumbnail`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val mediaRepo = FakeMediaRepository()
        val manager = createManager(backend, dispatcher, mediaRepository = mediaRepo)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.inspectCapabilities(forceRefresh = true)
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        // 1. Standalone RAW capture
        val rawResult = manager.capturePhoto(CapturePhotoOptions(format = StillCaptureFormat.RAW))
        advanceUntilIdle()
        assertEquals(StillCaptureFormat.RAW, rawResult.captureFormat)
        assertEquals("image/x-adobe-dng", rawResult.mimeType)
        assertEquals(rawResult.mediaUri, rawResult.rawMediaUri)
        assertTrue(rawResult.displayName.endsWith(".dng"))
        assertTrue(rawResult.captureGroupId.isNotEmpty())
        assertEquals(1, backend.activeSessions.last().rawCaptureCount)
        assertTrue(
            backend.activeSessions.last().lastRawDescription?.contains("Shutterly Camera") == true,
        )

        // 2. Simultaneous JPEG+RAW capture
        val pairResult =
            manager.capturePhoto(
                CapturePhotoOptions(
                    format = StillCaptureFormat.JPEG_RAW,
                    aspectRatio = "1:1",
                ),
            )
        advanceUntilIdle()
        assertEquals(StillCaptureFormat.JPEG_RAW, pairResult.captureFormat)
        assertEquals("image/jpeg", pairResult.mimeType)
        assertEquals("1:1", pairResult.aspectRatio)
        assertNotNull(pairResult.rawMediaUri)
        assertNotNull(pairResult.thumbnailUri)
        assertEquals(3060, pairResult.width)
        assertEquals(3060, pairResult.height)
        assertEquals(4080, pairResult.rawWidth)
        assertEquals(3060, pairResult.rawHeight)
        assertTrue(pairResult.rawDisplayName?.endsWith(".dng") == true)
        assertEquals(1, mediaRepo.savedPairs.size)
        val (jpegSaved, dngSaved) = mediaRepo.savedPairs.single()
        assertEquals(jpegSaved.captureGroupId, dngSaved.captureGroupId)
        assertTrue(jpegSaved.generateThumbnail)
        assertFalse(dngSaved.generateThumbnail)
      }

  @Test
  fun `capturePhoto gates HEIF on capability and encodes via HeifStillEncoder when supported`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val unsupportedBackend = FakeCameraSessionBackend(supportsHeif = false)
        val unsupportedManager = createManager(unsupportedBackend, dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        unsupportedManager.inspectCapabilities(forceRefresh = true)
        unsupportedManager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        var unsupportedErr: CameraSessionException? = null
        try {
          unsupportedManager.setStillCaptureConfig(
              StillCaptureConfigPatch(format = StillCaptureFormat.HEIF),
          )
        } catch (e: CameraSessionException) {
          unsupportedErr = e
        }
        assertNotNull(unsupportedErr)

        // Supported HEIF path
        val supportedBackend = FakeCameraSessionBackend(supportsHeif = true)
        val heifEncoder = FakeHeifStillEncoder()
        val mediaRepo = FakeMediaRepository()
        val supportedManager =
            createManager(
                supportedBackend,
                dispatcher,
                mediaRepository = mediaRepo,
                heifEncoder = heifEncoder,
            )
        supportedManager.inspectCapabilities(forceRefresh = true)
        supportedManager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        val heifResult =
            supportedManager.capturePhoto(CapturePhotoOptions(format = StillCaptureFormat.HEIF))
        advanceUntilIdle()
        assertEquals(StillCaptureFormat.HEIF, heifResult.captureFormat)
        assertEquals("image/heic", heifResult.mimeType)
        assertTrue(heifResult.displayName.endsWith(".heic"))
        assertEquals(1, heifEncoder.encodeCount)
      }

  @Test
  fun `getSupportedStillResolutions and setStillCaptureConfig resolve aspect-ratio sizes`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend, dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.inspectCapabilities(forceRefresh = true)
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        val fourThree = manager.getSupportedStillResolutions("0", "4:3")
        assertEquals(listOf(4080, 1920), fourThree.map { it.width })

        val oneOne = manager.getSupportedStillResolutions("0", "1:1")
        assertEquals(listOf(3060, 1440), oneOne.map { it.width })

        val cfg =
            manager.setStillCaptureConfig(
                StillCaptureConfigPatch(
                    aspectRatio = "1:1",
                    targetResolution = SizeInfo(3060, 3060, 9.36),
                ),
            )
        advanceUntilIdle()
        assertEquals("1:1", cfg.aspectRatio)
        assertEquals(3060, cfg.targetResolution?.width)
        assertEquals(4080, backend.bindCalls.last().targetStillSize?.width)
        assertEquals(3060, backend.bindCalls.last().targetStillSize?.height)
        assertEquals(StreamBindingMode.STILL_FULL_RES, backend.bindCalls.last().streamBindingMode)
      }

  @Test
  fun `bounded burst capture enforces in-flight save budget and drains cleanly on stopBurstCapture`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val gatedRepo = GatedBurstMediaRepository()
        val manager = createManager(backend, dispatcher, mediaRepository = gatedRepo)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        val burstEvents = mutableListOf<BurstCaptureEvent>()
        val shutterEvents = mutableListOf<ShutterEvent>()
        manager.addEventListener(
            object : CameraSessionEventListener {
              override fun onBurstCaptureEvent(event: BurstCaptureEvent) {
                burstEvents.add(event)
              }

              override fun onShutter(event: ShutterEvent) {
                shutterEvents.add(event)
              }
            },
        )

        manager.inspectCapabilities(forceRefresh = true)
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        // Gate MediaStore saves so we can observe bounded in-flight backpressure
        val saveGate = CompletableDeferred<Unit>()
        gatedRepo.nextGate = saveGate

        val startStatus =
            manager.startBurstCapture(
                BurstCaptureOptions(
                    maxFrames = 6,
                    maxInFlightCaptures = 1,
                    maxInFlightSaves = 2,
                ),
            )
        assertTrue(startStatus.isActive)
        assertEquals(6, startStatus.maxFrames)

        // Advance so capture loop fills the 2-save budget and suspends on the 3rd permit
        dispatcher.scheduler.runCurrent()
        assertEquals(2, manager.getBurstCaptureStatus().framesCaptured)
        assertEquals(0, manager.getBurstCaptureStatus().framesSaved)
        assertTrue(manager.getBurstCaptureStatus().inFlightSaves <= 2)

        // Stop early and release the save gate -> drains the 2 in-flight saves without capturing all 6
        val stopDeferred = async { manager.stopBurstCapture() }
        dispatcher.scheduler.runCurrent()
        saveGate.complete(Unit)
        advanceUntilIdle()

        val cancelledResult = stopDeferred.await()
        assertEquals(BurstCaptureState.CANCELLED, cancelledResult.state)
        assertEquals(2, cancelledResult.framesCaptured)
        assertEquals(2, cancelledResult.framesSaved)
        assertEquals(2, cancelledResult.items.size)
        assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
        assertFalse(manager.getBurstCaptureStatus().isActive)
        assertTrue(burstEvents.any { it.state == BurstCaptureState.CAPTURING })
        assertEquals(BurstCaptureState.CANCELLED, burstEvents.last().state)
        assertEquals(2, shutterEvents.size)

        // Second burst runs to full maxFrames completion without gate
        gatedRepo.nextGate = null
        manager.startBurstCapture(BurstCaptureOptions(maxFrames = 4, maxInFlightSaves = 2))
        advanceUntilIdle()

        val completedStatus = manager.getBurstCaptureStatus()
        assertEquals(BurstCaptureState.COMPLETED, completedStatus.state)
        assertEquals(4, completedStatus.framesCaptured)
        assertEquals(4, completedStatus.framesSaved)
        assertFalse(completedStatus.isActive)
        assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
      }

  @Test
  fun `attaches ImageAnalysis only when monitoring enabled, emits throttled histogram, and cleans up on disable or stop`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager =
            createManager(
                backend = backend,
                dispatcher = dispatcher,
                histogramThrottleMs = 100L,
                analyzerExecutor = Executor { it.run() },
            )
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)
        val overlayFrames = mutableListOf<MonitoringOverlayFrame>()
        var overlayClears = 0
        val sink =
            object : MonitoringOverlaySink {
              override fun onOverlayFrame(frame: MonitoringOverlayFrame) {
                overlayFrames.add(frame)
              }

              override fun clear() {
                overlayClears += 1
              }
            }
        val histograms = mutableListOf<HistogramUpdatedEvent>()
        manager.addEventListener(
            object : CameraSessionEventListener {
              override fun onHistogramUpdated(event: HistogramUpdatedEvent) {
                histograms.add(event)
              }
            },
        )
        manager.attachMonitoringOverlaySink(sink)

        // Populate capability registry so fixed-focus ultrawide (0.6x) detection is active
        manager.inspectCapabilities()

        // Default preview does NOT bind ImageAnalysis
        val initialPreview = manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()
        assertFalse(initialPreview.hasBoundImageAnalysis)
        assertFalse(backend.bindCalls.last().enableImageAnalysis)
        assertFalse(manager.getMonitoringConfig().isAnalyzerAttached)

        // Enabling histogram binds ImageAnalysis & attaches analyzer
        val enabledStatus =
            manager.setMonitoringConfig(
                MonitoringConfigPatch(
                    histogramEnabled = true,
                    focusPeakingEnabled = true,
                    focusPeakingColor = FocusPeakingColor.CYAN,
                    zebraEnabled = true,
                    zebraThreshold = 0.90f,
                ),
            )
        advanceUntilIdle()
        assertTrue(enabledStatus.isAnalyzerAttached)
        assertTrue(enabledStatus.focusPeakingActive)
        assertTrue(backend.bindCalls.last().enableImageAnalysis)
        val session = backend.activeSessions.last()
        assertEquals(1, session.analyzerAttachCount)

        // Feed two frames within 100ms throttle window (t=0 and t=20)
        val frame1 = createSyntheticYuvImageProxy(width = 8, height = 8, lumaValue = 40)
        val frame2 = createSyntheticYuvImageProxy(width = 8, height = 8, lumaValue = 250)
        session.emitAnalysisFrame(frame1)
        advanceTimeBy(20L)
        session.emitAnalysisFrame(frame2)
        assertEquals(1, histograms.size)
        assertTrue(overlayFrames.isNotEmpty())
        verify(exactly = 1) { frame1.close() }
        verify(exactly = 1) { frame2.close() }

        // Trailing coalesced histogram flushes after 100ms window expires
        advanceTimeBy(100L)
        assertEquals(2, histograms.size)
        assertEquals(1.0, histograms.last().highlightClippingRatio, 1e-6)

        // Switching to fixed-focus zoom (0.6x) auto-disables focus peaking while keeping zebra
        manager.setZoomRatio(0.6f)
        advanceUntilIdle()
        val ultrawideStatus = manager.getMonitoringConfig()
        assertTrue(ultrawideStatus.isFixedFocus)
        assertTrue(ultrawideStatus.focusPeakingEnabled)
        assertFalse(ultrawideStatus.focusPeakingActive)

        // Frame processed at 0.6x with zebra=false and peaking=true should clear overlay
        manager.setMonitoringConfig(MonitoringConfigPatch(zebraEnabled = false))
        val clearsBeforeFixedFrame = overlayClears
        val fixedFrame = createSyntheticYuvImageProxy(width = 8, height = 8, lumaValue = 40)
        session.emitAnalysisFrame(fixedFrame)
        verify(exactly = 1) { fixedFrame.close() }
        assertTrue(overlayClears > clearsBeforeFixedFrame)

        // Disabling peaking + zebra clears overlay immediately while keeping histogram analyzer
        val histOnly =
            manager.setMonitoringConfig(
                MonitoringConfigPatch(focusPeakingEnabled = false, zebraEnabled = false),
            )
        assertTrue(histOnly.isAnalyzerAttached)
        assertTrue(overlayClears >= 1)

        // Resetting all monitoring tools detaches ImageAnalysis and clears analyzer
        val resetStatus = manager.resetMonitoringConfig()
        advanceUntilIdle()
        assertFalse(resetStatus.isAnalyzerAttached)
        assertFalse(backend.bindCalls.last().enableImageAnalysis)
        assertTrue(session.analyzerClearCount >= 1)

        // Re-enable then stopPreview cleans up everything cleanly
        manager.setMonitoringConfig(MonitoringConfigPatch(histogramEnabled = true))
        advanceUntilIdle()
        val sessionBeforeStop = backend.activeSessions.last()
        manager.stopPreview()
        advanceUntilIdle()
        assertTrue(sessionBeforeStop.analyzerClearCount >= 1)
        assertFalse(manager.getMonitoringConfig().isAnalyzerAttached)
      }

  @Test
  fun `guided frame stream binds analysis only while active and throttles stale frames`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager =
        createManager(
            backend = backend,
            dispatcher = dispatcher,
            analyzerExecutor = Executor { it.run() },
        )
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    val initial = manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()
    assertFalse(initial.hasBoundImageAnalysis)

    val frames = mutableListOf<CameraAnalysisFrame>()
    val started =
        manager.startGuidedFrameStream(CameraFrameSink { frames.add(it) }, targetFps = 10)
    advanceUntilIdle()
    assertTrue(started.isEnabled)
    assertTrue(started.isAnalyzerAttached)
    assertEquals(10, started.targetFps)
    assertTrue(backend.bindCalls.last().enableImageAnalysis)
    val session = backend.activeSessions.last()
    assertEquals(1, session.analyzerAttachCount)

    val first = createSyntheticYuvImageProxy(width = 8, height = 8, lumaValue = 40)
    session.emitAnalysisFrame(first)
    assertEquals(1, frames.size)
    verify(exactly = 1) { first.close() }
    assertEquals("0", frames.single().cameraId)
    assertEquals("BACK", frames.single().lensFacing)
    assertEquals(90, frames.single().rotationDegrees)
    assertFalse(frames.single().isMirrored)

    // Second frame arrives inside the 100 ms budget window and is dropped, not queued.
    val throttled = createSyntheticYuvImageProxy(width = 8, height = 8, lumaValue = 50)
    session.emitAnalysisFrame(throttled)
    assertEquals(1, frames.size)
    verify(exactly = 1) { throttled.close() }

    advanceTimeBy(100L)
    val third = createSyntheticYuvImageProxy(width = 8, height = 8, lumaValue = 60)
    session.emitAnalysisFrame(third)
    assertEquals(2, frames.size)
    verify(exactly = 1) { third.close() }

    val activeStatus = manager.getGuidedFrameStreamStatus()
    assertEquals(2L, activeStatus.framesDispatched)
    assertEquals(1L, activeStatus.framesThrottled)

    val stopped = manager.stopGuidedFrameStream()
    advanceUntilIdle()
    assertFalse(stopped.isEnabled)
    assertFalse(stopped.isAnalyzerAttached)
    assertFalse(backend.bindCalls.last().enableImageAnalysis)
    assertTrue(session.analyzerClearCount >= 1)
  }

  @Test
  fun `guided frame stream reports front lens mirroring and keeps monitoring analysis bound`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager =
            createManager(
                backend = backend,
                dispatcher = dispatcher,
                analyzerExecutor = Executor { it.run() },
            )
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.startPreview(lifecycleOwner, cameraId = "1", lensFacing = "FRONT")
        advanceUntilIdle()
        manager.setMonitoringConfig(MonitoringConfigPatch(histogramEnabled = true))
        advanceUntilIdle()
        val frames = mutableListOf<CameraAnalysisFrame>()
        manager.startGuidedFrameStream(CameraFrameSink { frames.add(it) })
        advanceUntilIdle()

        val session = backend.activeSessions.last()
        session.emitAnalysisFrame(createSyntheticYuvImageProxy(width = 8, height = 8, lumaValue = 40))

        assertEquals(1, frames.size)
        assertEquals("1", frames.single().cameraId)
        assertEquals("FRONT", frames.single().lensFacing)
        assertTrue(frames.single().isMirrored)

        // Histogram monitoring still needs ImageAnalysis after guided mode stops.
        manager.stopGuidedFrameStream()
        advanceUntilIdle()
        assertTrue(backend.bindCalls.last().enableImageAnalysis)
        assertTrue(manager.getMonitoringConfig().isAnalyzerAttached)
      }

  @Test
  fun `guided stream normalizes Pro RAW full-res binding to JPEG photo and attaches analysis`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager =
            createManager(
                backend = backend,
                dispatcher = dispatcher,
                analyzerExecutor = Executor { it.run() },
            )
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()
        manager.setStillCaptureConfig(
            StillCaptureConfigPatch(
                format = StillCaptureFormat.RAW,
                proPhotoMode = true,
                fullResolution = true,
            ),
        )
        advanceUntilIdle()
        assertEquals(StreamBindingMode.STILL_FULL_RES, backend.bindCalls.last().streamBindingMode)

        val frames = mutableListOf<CameraAnalysisFrame>()
        val started =
            manager.startGuidedFrameStream(CameraFrameSink { frames.add(it) }, targetFps = 20)
        advanceUntilIdle()

        assertTrue(started.isEnabled)
        assertTrue(started.isAnalyzerAttached)
        val guidedBind = backend.bindCalls.last()
        assertEquals(StreamBindingMode.PHOTO_AND_VIDEO, guidedBind.streamBindingMode)
        assertEquals(StillCaptureFormat.JPEG, guidedBind.stillOutputFormat)
        assertTrue(guidedBind.enableImageAnalysis)
        assertEquals(StillCaptureFormat.JPEG, manager.getStillCaptureConfig().format)
        assertFalse(manager.getStillCaptureConfig().proPhotoMode)
        assertFalse(manager.getStillCaptureConfig().fullResolution)

        val session = backend.activeSessions.last()
        session.emitAnalysisFrame(createSyntheticYuvImageProxy(width = 8, height = 8, lumaValue = 40))
        assertEquals(1, frames.size)
        manager.stopGuidedFrameStream()
      }

  @Test
  fun `guided stream normalizes 10-bit HDR video-only binding to photo and analysis`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager =
        createManager(
            backend = backend,
            dispatcher = dispatcher,
            analyzerExecutor = Executor { it.run() },
        )
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.inspectCapabilities()
    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()
    manager.setVideoConfig(
        VideoConfigPatch(
            resolution = VideoResolutionPreset.UHD_4K,
            fps = 60,
            hdrMode = VideoHdrMode.HLG10,
        ),
    )
    advanceUntilIdle()
    assertEquals(StreamBindingMode.VIDEO_ONLY, backend.bindCalls.last().streamBindingMode)

    val started = manager.startGuidedFrameStream(CameraFrameSink {})
    advanceUntilIdle()

    assertTrue(started.isEnabled)
    assertTrue(started.isAnalyzerAttached)
    val guidedBind = backend.bindCalls.last()
    assertEquals(StreamBindingMode.PHOTO_AND_VIDEO, guidedBind.streamBindingMode)
    assertEquals(StillCaptureFormat.JPEG, guidedBind.stillOutputFormat)
    assertTrue(guidedBind.enableImageAnalysis)
    assertEquals(VideoHdrMode.SDR, manager.getVideoConfig().hdrMode)
    manager.stopGuidedFrameStream()
  }

  @Test
  fun `bindWithStreamPolicy falls back gracefully when ImageAnalysis conflicts with 4-stream limits`() {
    var fallbackCalls = 0
    val result =
        bindWithStreamPolicy(
            streamBindingMode = StreamBindingMode.PHOTO_AND_VIDEO,
            preferVideoOnFallback = false,
            enableImageAnalysis = true,
            bindBoth = { "both" },
            bindImageOnly = { "imageOnly" },
            bindVideoOnly = { "videoOnly" },
            bindBothWithAnalysis = { throw IllegalArgumentException("4-stream limit exceeded") },
            bindImageWithAnalysis = { "imageWithAnalysis" },
            bindVideoWithAnalysis = { "videoWithAnalysis" },
            onFallback = { fallbackCalls += 1 },
        )

    assertEquals("imageWithAnalysis", result.camera)
    assertTrue(result.hasBoundImageCapture)
    assertFalse(result.hasBoundVideoCapture)
    assertTrue(result.hasBoundImageAnalysis)
    assertEquals(1, fallbackCalls)
  }

  @Test
  fun `setVideoConfig gates capabilities, rebinds HDR to video-only, routes external mic, and applies presets`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val fakeAudioSource =
            object : AudioDeviceSource {
              var devices =
                  listOf(
                      AudioInputDeviceInfo(
                          id = "builtin",
                          deviceId = 1,
                          name = "Built-in Mic",
                          type = AudioInputType.BUILTIN,
                          isExternal = false,
                          isDefault = true,
                      ),
                      AudioInputDeviceInfo(
                          id = "device_55",
                          deviceId = 55,
                          name = "USB-C Shure MV7",
                          type = AudioInputType.USB,
                          isExternal = true,
                          isDefault = false,
                      ),
                  )
              var preparedRoute: AudioRoutePlan? = null
              var releaseCount = 0

              override fun getInputDevices(): List<AudioInputDeviceInfo> = devices

              override fun registerDeviceCallback(onChanged: () -> Unit): () -> Unit = {}

              override fun prepareAudioRoute(plan: AudioRoutePlan) {
                preparedRoute = plan
              }

              override fun releaseAudioRoute() {
                releaseCount += 1
              }
            }
        val manager =
            createManager(
                backend = backend,
                dispatcher = dispatcher,
                audioDeviceSource = fakeAudioSource,
            )
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        manager.inspectCapabilities()
        manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
        advanceUntilIdle()

        // Requesting 10-bit HLG with H264 forces HEVC + VIDEO_ONLY stream binding
        val hdrVideo =
            manager.setVideoConfig(
                VideoConfigPatch(
                    resolution = VideoResolutionPreset.UHD_4K,
                    fps = 60,
                    stabilizationMode = VideoStabilizationMode.OIS_EIS,
                    codec = VideoCodec.H264,
                    bitrateTier = VideoBitrateTier.HIGH,
                    hdrMode = VideoHdrMode.HLG10,
                    audioInputId = "device_55",
                ),
            )
        advanceUntilIdle()
        assertEquals(VideoCodec.HEVC, hdrVideo.codec)
        assertEquals(VideoHdrMode.HLG10, hdrVideo.hdrMode)
        assertEquals(60, hdrVideo.fps)
        assertEquals(VideoStabilizationMode.OIS_EIS, hdrVideo.stabilizationMode)
        assertEquals(StreamBindingMode.VIDEO_ONLY, backend.bindCalls.last().streamBindingMode)
        assertEquals(hdrVideo, backend.bindCalls.last().videoConfig)

        // Start recording using USB-C mic -> routes to MediaRecorder.AudioSource.MIC
        val recStatus = manager.startRecording(StartVideoRecordingOptions(enableAudio = true))
        advanceUntilIdle()
        assertEquals("device_55", recStatus.activeAudioInputId)
        assertEquals("USB", recStatus.activeAudioInputType)
        assertFalse(recStatus.audioFallbackToBuiltin)
        assertEquals(MediaRecorder.AudioSource.MIC, fakeAudioSource.preparedRoute?.mediaRecorderAudioSource)

        val session = backend.activeSessions.last()
        session.emitVideoEvent(
            VideoRecordHardwareEvent.Finalized(
                outputFile = session.lastVideoOutputFile!!,
                elapsedDurationMs = 1500L,
                bytesWritten = 123_456L,
            ),
        )
        advanceUntilIdle()
        assertTrue(fakeAudioSource.releaseCount >= 1)

        // Applying a shooting preset restores Pro controls, still format, and video settings
        manager.applyShootingPreset(
            lifecycleOwner = lifecycleOwner,
            cameraSettings =
                ProPresetCameraSettings(
                    cameraId = "0",
                    lensFacing = "BACK",
                    zoomRatio = 1.0f,
                    aspectRatio = "4:3",
                    captureFormat = "JPEG",
                    proPhotoMode = false,
                    isoMode = "MANUAL",
                    manualIso = 200,
                    exposureCompensationIndex = 4,
                ),
            videoSettings =
                ProPresetVideoSettings(
                    resolution = "1080P",
                    fps = 30,
                    stabilizationMode = "EIS",
                    codec = "H264",
                    bitrateTier = "STANDARD",
                    hdrMode = "SDR",
                    audioInputId = "builtin",
                ),
        )
        advanceUntilIdle()

        val restoredPro = manager.getProControlState()
        assertEquals(ProControlMode.MANUAL, restoredPro.isoMode)
        assertEquals(200, restoredPro.manualIso)
        val restoredVideo = manager.getVideoConfig()
        assertEquals(VideoResolutionPreset.FHD_1080P, restoredVideo.resolution)
        assertEquals(30, restoredVideo.fps)
        assertEquals(VideoHdrMode.SDR, restoredVideo.hdrMode)
        assertEquals("builtin", restoredVideo.audioInputId)
      }

  private fun createSyntheticYuvImageProxy(
      width: Int,
      height: Int,
      lumaValue: Int,
  ): ImageProxy {
    val yBytes = ByteArray(width * height) { lumaValue.toByte() }
    // Inject a single contrast step so focus peaking also triggers when enabled
    if (width >= 6 && height >= 4) {
      yBytes[2 * width + 3] = 240.toByte()
    }
    val uBytes = ByteArray((width / 2) * (height / 2)) { 128.toByte() }
    val vBytes = ByteArray((width / 2) * (height / 2)) { 128.toByte() }

    val yPlane = mockk<ImageProxy.PlaneProxy>()
    every { yPlane.buffer } returns ByteBuffer.wrap(yBytes)
    every { yPlane.rowStride } returns width
    every { yPlane.pixelStride } returns 1

    val uPlane = mockk<ImageProxy.PlaneProxy>()
    every { uPlane.buffer } returns ByteBuffer.wrap(uBytes)
    every { uPlane.rowStride } returns width / 2
    every { uPlane.pixelStride } returns 1

    val vPlane = mockk<ImageProxy.PlaneProxy>()
    every { vPlane.buffer } returns ByteBuffer.wrap(vBytes)
    every { vPlane.rowStride } returns width / 2
    every { vPlane.pixelStride } returns 1

    val info = mockk<ImageInfo>()
    every { info.rotationDegrees } returns 90

    val proxy = mockk<ImageProxy>(relaxed = true)
    every { proxy.format } returns ImageFormat.YUV_420_888
    every { proxy.width } returns width
    every { proxy.height } returns height
    every { proxy.planes } returns arrayOf(yPlane, uPlane, vPlane)
    every { proxy.imageInfo } returns info
    return proxy
  }

  private fun createManager(
      backend: FakeCameraSessionBackend,
      dispatcher: TestDispatcher,
      recoveryDelaysMs: List<Long> = listOf(10L, 20L, 30L),
      eventThrottleMs: Long = 0L,
      histogramThrottleMs: Long = 0L,
      analyzerExecutor: Executor? = null,
      audioDeviceSource: AudioDeviceSource? = null,
      mediaRepository: MediaRepository = FakeMediaRepository(),
      jpegCropper: JpegAspectCropper = FakeJpegAspectCropper(),
      audioPermissionGranted: Boolean = true,
      heifEncoder: HeifStillEncoder = FakeHeifStillEncoder(),
  ): CameraSessionManager {
    val appContext = mockk<Context>(relaxed = true)
    val cacheDir = File(System.getProperty("java.io.tmpdir"), "shutterly_test_cache")
    io.mockk.every { appContext.cacheDir } returns cacheDir
    return CameraSessionManager(
        appContext = appContext,
        backend = backend,
        permissionChecker = { true },
        mainDispatcher = dispatcher,
        defaultDispatcher = dispatcher,
        recoveryDelaysMs = recoveryDelaysMs,
        eventThrottleMs = eventThrottleMs,
        clockMs = { dispatcher.scheduler.currentTime },
        defaultMeteringPointSource = PreviewMeteringPointSource { _, _ ->
          mockk<MeteringPoint>(relaxed = true)
        },
        mediaRepository = mediaRepository,
        jpegCropper = jpegCropper,
        displayRotationProvider = { Surface.ROTATION_0 },
        wallClockMs = { 1_765_539_679_000L },
        audioPermissionChecker = { audioPermissionGranted },
        heifEncoder = heifEncoder,
        ioDispatcher = dispatcher,
        histogramThrottleMs = histogramThrottleMs,
        analyzerExecutor = analyzerExecutor,
        audioDeviceSource = audioDeviceSource,
    )
  }

  private class FakeCameraSessionBackend(
      var canBindSimultaneously: Boolean = true,
      var supportsHeif: Boolean = false,
  ) : CameraSessionBackend {
    data class BindCall(
        val cameraId: String?,
        val lensFacing: String,
        val aspectRatio: String,
        val preferVideoOnFallback: Boolean,
        val streamBindingMode: StreamBindingMode = StreamBindingMode.PHOTO_AND_VIDEO,
        val stillOutputFormat: StillCaptureFormat = StillCaptureFormat.JPEG,
        val targetStillSize: SizeInfo? = null,
        val enableImageAnalysis: Boolean = false,
        val videoConfig: ResolvedVideoConfig = ResolvedVideoConfig(),
        val videoAudioSource: Int = MediaRecorder.AudioSource.CAMCORDER,
    )

    val bindCalls = mutableListOf<BindCall>()
    val activeSessions = mutableListOf<FakeBoundSession>()
    var unbindCount = 0
    var failNextBinds = 0
    var isStarted = true
    var lifecycleCallbacks: SessionLifecycleCallbacks? = null

    override suspend fun inspectCapabilities(): CameraCapabilityMatrixSnapshot =
        CameraCapabilityMatrixSnapshot(
            generatedAtMs = 1L,
            deviceManufacturer = "samsung",
            deviceModel = "SM-S931B",
            sdkInt = 36,
            logicalCameraIdCount = 4,
            totalEnumeratedCameraCount = 6,
            cameraXAvailable = true,
            cameraXExtensionsAvailable = true,
            cameraXError = null,
            cameras =
                listOf(
                    fakeCameraDevice(
                        cameraId = "0",
                        facing = "BACK",
                        isLogical = true,
                        physicalIds = listOf("2", "5", "6"),
                        zoomRange = FloatRangeInfo(0.6f, 10.0f),
                        minFocusDiopters = 10.0f,
                        hasFlash = true,
                    ),
                    fakeCameraDevice(
                        cameraId = "1",
                        facing = "FRONT",
                        isLogical = false,
                        physicalIds = emptyList(),
                        zoomRange = FloatRangeInfo(1.0f, 8.0f),
                        minFocusDiopters = 5.0f,
                        hasFlash = false,
                    ),
                    fakeCameraDevice(
                        cameraId = "2",
                        facing = "BACK",
                        isLogical = false,
                        physicalIds = emptyList(),
                        zoomRange = FloatRangeInfo(1.0f, 8.0f),
                        minFocusDiopters = 0.0f,
                        hasFlash = true,
                    ),
                    fakeCameraDevice(
                        cameraId = "3",
                        facing = "FRONT",
                        isLogical = false,
                        physicalIds = emptyList(),
                        zoomRange = FloatRangeInfo(1.0f, 8.0f),
                        minFocusDiopters = 5.0f,
                        hasFlash = false,
                    ),
                    fakeCameraDevice(
                        cameraId = "5",
                        facing = "BACK",
                        isLogical = false,
                        listed = false,
                        parentIds = listOf("0"),
                        physicalIds = emptyList(),
                        zoomRange = FloatRangeInfo(1.0f, 8.0f),
                        minFocusDiopters = 10.0f,
                        hasFlash = true,
                        focalMm = 5.4f,
                        aperture = 1.8f,
                    ),
                    fakeCameraDevice(
                        cameraId = "6",
                        facing = "BACK",
                        isLogical = false,
                        listed = false,
                        parentIds = listOf("0"),
                        physicalIds = emptyList(),
                        zoomRange = FloatRangeInfo(1.0f, 8.0f),
                        minFocusDiopters = 2.5f,
                        hasFlash = true,
                        focalMm = 7.0f,
                        aperture = 2.4f,
                    ),
                ),
        )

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
      if (failNextBinds > 0) {
        failNextBinds -= 1
        throw IllegalStateException("Simulated bind failure")
      }
      bindCalls.add(
          BindCall(
              cameraId = cameraId,
              lensFacing = lensFacing,
              aspectRatio = aspectRatio,
              preferVideoOnFallback = preferVideoOnFallback,
              streamBindingMode = streamBindingMode,
              stillOutputFormat = stillOutputFormat,
              targetStillSize = targetStillSize,
              enableImageAnalysis = enableImageAnalysis,
              videoConfig = videoConfig,
              videoAudioSource = videoAudioSource,
          ),
      )
      val resolvedId = cameraId ?: if (lensFacing == "FRONT") "1" else "0"
      val zoomRange =
          when (resolvedId) {
            "0" -> FloatRangeInfo(0.6f, 10.0f)
            else -> FloatRangeInfo(1.0f, 8.0f)
          }
      val hasImage =
          when (streamBindingMode) {
            StreamBindingMode.STILL_FULL_RES -> true
            StreamBindingMode.VIDEO_ONLY -> false
            StreamBindingMode.PHOTO_AND_VIDEO -> canBindSimultaneously || !preferVideoOnFallback
          }
      val hasVideo =
          when (streamBindingMode) {
            StreamBindingMode.STILL_FULL_RES -> false
            StreamBindingMode.VIDEO_ONLY -> true
            StreamBindingMode.PHOTO_AND_VIDEO -> canBindSimultaneously || preferVideoOnFallback
          }
      val session =
          FakeBoundSession(
              resolvedCameraId = resolvedId,
              zoomRange = zoomRange,
              hasFlash = resolvedId != "1",
              hasBoundImageCapture = hasImage,
              hasBoundVideoCapture = hasVideo,
              hasBoundImageAnalysis = enableImageAnalysis,
              boundOutputFormat = stillOutputFormat,
              boundAudioSource = videoAudioSource,
          )
      activeSessions.add(session)
      return session
    }

    override fun unbindAll() {
      unbindCount += 1
    }

    override fun registerLifecycleObserver(
        lifecycleOwner: LifecycleOwner,
        callbacks: SessionLifecycleCallbacks,
    ): () -> Unit {
      lifecycleCallbacks = callbacks
      return { lifecycleCallbacks = null }
    }

    override fun isLifecycleAtLeastStarted(lifecycleOwner: LifecycleOwner): Boolean = isStarted

    private fun fakeCameraDevice(
        cameraId: String,
        facing: String,
        isLogical: Boolean,
        physicalIds: List<String>,
        zoomRange: FloatRangeInfo,
        minFocusDiopters: Float,
        hasFlash: Boolean,
        listed: Boolean = true,
        parentIds: List<String> = emptyList(),
        focalMm: Float = if (cameraId == "2") 2.2f else 5.4f,
        aperture: Float = 1.8f,
    ): CameraDeviceCapability =
        CameraDeviceCapability(
            cameraId = cameraId,
            listedInCameraIdList = listed,
            isPhysicalOnly = !listed && parentIds.isNotEmpty(),
            parentLogicalIds = parentIds,
            lensFacing = facing,
            hardwareLevel = "LEVEL_3",
            isLogicalMultiCamera = isLogical,
            physicalCameraIds = physicalIds,
            sensorOrientation = 90,
            focalLengthsMm = listOf(focalMm),
            aperturesFNumber = listOf(aperture),
            sensorPhysicalSizeMm = null,
            pixelArraySize = SizeInfo(4080, 3060, 12.48),
            activeArraySize = SizeInfo(4080, 3060, 12.48),
            capabilities = listOf("BACKWARD_COMPATIBLE"),
            supportsRaw = true,
            supportsManualSensor = true,
            supportsManualPostProcessing = true,
            supportsReadSensorSettings = true,
            supportsBurstCapture = true,
            supportsTenBitDynamicRange = true,
            supportsUltraHighResolution = false,
            streamCapabilities =
                listOf(
                    FormatStreamCapabilities(
                        formatCode = ImageFormat.JPEG,
                        formatName = "JPEG",
                        outputCount = 3,
                        maxResolution = SizeInfo(4080, 3060, 12.48),
                        minResolution = SizeInfo(1920, 1080, 2.07),
                        highResolutionCount = 0,
                        maxHighResolution = null,
                        sampleResolutions =
                            listOf(
                                SizeInfo(4080, 3060, 12.48),
                                SizeInfo(3840, 2160, 8.29),
                                SizeInfo(1920, 1440, 2.76),
                            ),
                        resolutions =
                            listOf(
                                SizeInfo(4080, 3060, 12.48),
                                SizeInfo(3840, 2160, 8.29),
                                SizeInfo(1920, 1440, 2.76),
                                SizeInfo(1920, 1080, 2.07),
                            ),
                    ),
                ),
            maxResolutionStreamCapabilities = emptyList(),
            manualSensor =
                ManualSensorCapabilities(
                    isoRange = IntRangeInfo(25, 3200),
                    exposureTimeRangeNs = LongRangeInfo(49_854L, 149_993_768L),
                    maxAnalogSensitivity = 403,
                    focusDistanceCalibration = "APPROXIMATE",
                    minimumFocusDistanceDiopters = minFocusDiopters,
                    hyperfocalDistanceDiopters = 0.25f,
                    exposureCompensationRange = IntRangeInfo(-20, 20),
                    exposureCompensationStep = 0.1,
                    zoomRatioRange = zoomRange,
                    aeModes = listOf("ON"),
                    afModes =
                        if (minFocusDiopters > 0f) listOf("CONTINUOUS_PICTURE") else listOf("OFF"),
                    awbModes = listOf("OFF", "AUTO", "DAYLIGHT"),
                    opticalStabilizationModes = listOf("ON"),
                    videoStabilizationModes = listOf("ON"),
                    colorCorrectionModes = listOf("FAST", "TRANSFORM_MATRIX", "CCT"),
                    colorTemperatureRange = IntRangeInfo(2000, 10000),
                    aeLockAvailable = true,
                    awbLockAvailable = true,
                    supportsManualWhiteBalance = true,
                    supportsColorTemperature = true,
                ),
            cameraXExtensions = listOf(CameraExtensionStatus("NIGHT", 4, true)),
            hasFlashUnit = hasFlash,
            supportedStillFormats =
                if (supportsHeif) listOf("JPEG", "RAW_SENSOR", "HEIC")
                else listOf("JPEG", "RAW_SENSOR"),
            supportsHeif = supportsHeif,
            supportsOpticalStabilization = cameraId == "0" || cameraId == "5" || cameraId == "6",
            videoCapabilities =
                VideoCapabilitiesSummary(
                    supportedQualities = listOf("UHD", "FHD", "HD", "SD"),
                    supportedResolutions =
                        listOf(
                            SizeInfo(3840, 2160, 8.29),
                            SizeInfo(1920, 1080, 2.07),
                            SizeInfo(1280, 720, 0.92),
                        ),
                    aeTargetFpsRanges =
                        listOf(
                            IntRangeInfo(24, 24),
                            IntRangeInfo(30, 30),
                            IntRangeInfo(60, 60),
                        ),
                    supportedFrameRates = listOf(24, 30, 60),
                    stabilizationModes = listOf("OFF", "ON"),
                    supportsVideoStabilization = true,
                    supportsOpticalStabilization = cameraId == "0" || cameraId == "5" || cameraId == "6",
                    supportedCodecs = listOf("H264", "HEVC"),
                    supportedDynamicRangeProfiles = listOf("SDR", "HLG10", "HDR10"),
                    supportsTenBitHdr = cameraId == "0",
                ),
        )
  }

  private class FakeBoundSession(
      override val resolvedCameraId: String?,
      private val zoomRange: FloatRangeInfo = FloatRangeInfo(0.6f, 10.0f),
      var hasFlash: Boolean = true,
      override val hasBoundImageCapture: Boolean = true,
      override val hasBoundVideoCapture: Boolean = true,
      override val hasBoundImageAnalysis: Boolean = false,
      override val boundOutputFormat: StillCaptureFormat = StillCaptureFormat.JPEG,
      override val boundAudioSource: Int = MediaRecorder.AudioSource.CAMCORDER,
  ) : BoundCameraSession {
    var analyzerAttachCount = 0
    var analyzerClearCount = 0
    private var imageAnalyzer: ((ImageProxy) -> Unit)? = null
    var rawCaptureCount = 0
    var rawJpegCaptureCount = 0
    var lastRawDescription: String? = null
    var observerAttachCount = 0
    var observerDetachCount = 0
    var focusMeteringSupported = true
    var focusSuccessfulResult = true
    var cancelFocusCount = 0
    var torchEnabled = false
    var lastImageCaptureFlashMode = ImageCapture.FLASH_MODE_OFF
    var lastTargetRotation = -1
    var lastVideoTargetRotation = -1
    var lastVideoOutputFile: File? = null
    var lastWithAudioEnabled: Boolean? = null
    var lastVideoRecordingPaused = false
    var lastVideoRecordingStopped = false
    val focusFlagsHistory = mutableListOf<Int>()
    val appliedRequests = mutableListOf<Camera2ManualCaptureRequest>()
    var clearCamera2Count = 0

    private var currentZoom = 1.0f
    private var currentLinearZoom =
        ((1.0f - zoomRange.min) / (zoomRange.max - zoomRange.min)).coerceIn(0f, 1f)
    private var currentExposureIndex = 0
    private var listener: ((CameraHardwareStateEvent) -> Unit)? = null
    private var zoomListener: ((RawZoomState) -> Unit)? = null
    private var telemetryListener: ((LiveCaptureTelemetry) -> Unit)? = null
    private var videoEventListener: ((VideoRecordHardwareEvent) -> Unit)? = null

    override fun setSurfaceProvider(provider: Preview.SurfaceProvider?) = Unit

    override fun setImageAnalyzer(executor: Executor, analyzer: (ImageProxy) -> Unit) {
      analyzerAttachCount += 1
      imageAnalyzer = analyzer
    }

    override fun clearImageAnalyzer() {
      analyzerClearCount += 1
      imageAnalyzer = null
    }

    fun emitAnalysisFrame(imageProxy: ImageProxy) {
      imageAnalyzer?.invoke(imageProxy)
    }

    override fun observeCameraState(onEvent: (CameraHardwareStateEvent) -> Unit): () -> Unit {
      observerAttachCount += 1
      listener = onEvent
      return {
        observerDetachCount += 1
        listener = null
      }
    }

    override fun observeZoomState(onZoomChanged: (RawZoomState) -> Unit): () -> Unit {
      zoomListener = onZoomChanged
      return { zoomListener = null }
    }

    override fun getZoomRange(): FloatRangeInfo = zoomRange

    override fun getCurrentZoomState(): RawZoomState =
        RawZoomState(
            zoomRatio = currentZoom,
            linearZoom = currentLinearZoom,
            minZoomRatio = zoomRange.min,
            maxZoomRatio = zoomRange.max,
        )

    override suspend fun setZoomRatio(zoomRatio: Float) {
      currentZoom = zoomRatio.coerceIn(zoomRange.min, zoomRange.max)
      currentLinearZoom =
          ((currentZoom - zoomRange.min) / (zoomRange.max - zoomRange.min)).coerceIn(0f, 1f)
      zoomListener?.invoke(getCurrentZoomState())
    }

    override suspend fun setLinearZoom(linearZoom: Float) {
      currentLinearZoom = linearZoom.coerceIn(0f, 1f)
      currentZoom = zoomRange.min + (zoomRange.max - zoomRange.min) * currentLinearZoom
      zoomListener?.invoke(getCurrentZoomState())
    }

    override fun isFocusMeteringSupported(point: MeteringPoint, flags: Int): Boolean =
        focusMeteringSupported

    override suspend fun startFocusAndMetering(
        point: MeteringPoint,
        flags: Int,
        autoCancelSeconds: Long,
    ): Boolean {
      focusFlagsHistory.add(flags)
      return focusSuccessfulResult
    }

    override suspend fun cancelFocusAndMetering() {
      cancelFocusCount += 1
    }

    override fun getExposureCapability(): RawExposureCapability =
        RawExposureCapability(
            isSupported = true,
            range = IntRangeInfo(-20, 20),
            stepEv = 0.1,
            currentIndex = currentExposureIndex,
        )

    override suspend fun setExposureCompensationIndex(index: Int): Int {
      currentExposureIndex = index.coerceIn(-20, 20)
      return currentExposureIndex
    }

    override fun hasFlashUnit(): Boolean = hasFlash

    override fun setImageCaptureFlashMode(flashMode: Int) {
      lastImageCaptureFlashMode = flashMode
    }

    override suspend fun setTorchEnabled(enabled: Boolean) {
      torchEnabled = enabled
    }

    override fun setTargetRotation(surfaceRotation: Int) {
      lastTargetRotation = surfaceRotation
    }

    override fun setVideoTargetRotation(surfaceRotation: Int) {
      lastVideoTargetRotation = surfaceRotation
    }

    override fun observeCaptureTelemetry(onTelemetry: (LiveCaptureTelemetry) -> Unit): () -> Unit {
      telemetryListener = onTelemetry
      return { telemetryListener = null }
    }

    override suspend fun applyCamera2CaptureRequestOptions(request: Camera2ManualCaptureRequest) {
      appliedRequests.add(request)
    }

    override suspend fun clearCamera2CaptureRequestOptions() {
      clearCamera2Count += 1
    }

    fun emitTelemetry(telemetry: LiveCaptureTelemetry) {
      telemetryListener?.invoke(telemetry)
    }

    fun emitState(event: CameraHardwareStateEvent) {
      listener?.invoke(event)
    }

    fun emitVideoEvent(event: VideoRecordHardwareEvent) {
      videoEventListener?.invoke(event)
    }

    override suspend fun captureJpegToFile(outputFile: File): SmokeCaptureResult =
        captureJpegToFile(outputFile, onShutter = null)

    override suspend fun captureJpegToFile(
        outputFile: File,
        onShutter: (() -> Unit)?,
    ): SmokeCaptureResult {
      if (!hasBoundImageCapture) {
        throw CameraSessionException("ImageCapture is not bound for the active session.")
      }
      outputFile.parentFile?.mkdirs()
      outputFile.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
      onShutter?.invoke()
      return SmokeCaptureResult(
          filePath = outputFile.absolutePath,
          fileSizeBytes = 2048L,
          width = 4080,
          height = 3060,
          captureDurationMs = 45L,
          cameraId = resolvedCameraId ?: "0",
      )
    }

    override fun supportsRawOutput(): Boolean = true

    override fun supportsSimultaneousRawJpeg(): Boolean = true

    override suspend fun captureRawToFile(
        outputFile: File,
        rotationDegrees: Int,
        description: String?,
        onShutter: (() -> Unit)?,
    ): SmokeCaptureResult {
      if (!hasBoundImageCapture) {
        throw CameraSessionException("ImageCapture is not bound for the active session.")
      }
      rawCaptureCount += 1
      lastRawDescription = description
      outputFile.parentFile?.mkdirs()
      outputFile.writeBytes(byteArrayOf(0x49, 0x49, 0x2A, 0x00, 0x08, 0x00))
      onShutter?.invoke()
      return SmokeCaptureResult(
          filePath = outputFile.absolutePath,
          fileSizeBytes = 24_000_000L,
          width = 4080,
          height = 3060,
          captureDurationMs = 95L,
          cameraId = resolvedCameraId ?: "0",
      )
    }

    override suspend fun captureRawAndJpegToFiles(
        rawOutputFile: File,
        jpegOutputFile: File,
        onShutter: (() -> Unit)?,
    ): RawJpegCaptureFilesResult {
      if (!hasBoundImageCapture) {
        throw CameraSessionException("ImageCapture is not bound for the active session.")
      }
      rawJpegCaptureCount += 1
      rawOutputFile.parentFile?.mkdirs()
      rawOutputFile.writeBytes(byteArrayOf(0x49, 0x49, 0x2A, 0x00, 0x08, 0x00))
      jpegOutputFile.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
      onShutter?.invoke()
      return RawJpegCaptureFilesResult(
          rawFilePath = rawOutputFile.absolutePath,
          rawFileSizeBytes = 24_000_000L,
          rawWidth = 4080,
          rawHeight = 3060,
          jpegFilePath = jpegOutputFile.absolutePath,
          jpegFileSizeBytes = 2048L,
          jpegWidth = 4080,
          jpegHeight = 3060,
          captureDurationMs = 110L,
          cameraId = resolvedCameraId ?: "0",
      )
    }

    override fun startVideoRecording(
        outputFile: File,
        withAudioEnabled: Boolean,
        onEvent: (VideoRecordHardwareEvent) -> Unit,
    ): ActiveVideoRecording {
      if (!hasBoundVideoCapture) {
        throw CameraSessionException("VideoCapture is not bound for the active session.")
      }
      outputFile.parentFile?.mkdirs()
      lastVideoOutputFile = outputFile
      lastWithAudioEnabled = withAudioEnabled
      lastVideoRecordingPaused = false
      lastVideoRecordingStopped = false
      videoEventListener = onEvent
      return object : ActiveVideoRecording {
        override fun pause() {
          lastVideoRecordingPaused = true
        }

        override fun resume() {
          lastVideoRecordingPaused = false
        }

        override fun stop() {
          lastVideoRecordingStopped = true
        }
      }
    }
  }

  private class FakeMediaRepository : MediaRepository {
    val savedRequests = mutableListOf<PhotoSaveRequest>()
    val savedVideoRequests = mutableListOf<VideoSaveRequest>()
    val savedPairs = mutableListOf<Pair<PhotoSaveRequest, PhotoSaveRequest>>()
    private val seq = AtomicInteger(100)

    override suspend fun saveCapturedPhoto(request: PhotoSaveRequest): SavedPhotoMedia {
      savedRequests.add(request)
      val id = seq.incrementAndGet()
      val name = request.displayName ?: "SHT_${id}.jpg"
      return SavedPhotoMedia(
          mediaUri = "content://media/external/images/media/$id",
          displayName = name,
          relativePath = request.relativePath,
          mimeType = request.mimeType,
          fileSizeBytes = request.sourceFile.length().coerceAtLeast(1024L),
          width = request.width,
          height = request.height,
          capturedAtMs = request.capturedAtMs,
          thumbnailUri =
              if (request.generateThumbnail) "file:///cache/thumbnails/SHT_${id}_thumb.jpg" else null,
          thumbnailWidth = if (request.generateThumbnail) 360 else 0,
          thumbnailHeight = if (request.generateThumbnail) 360 else 0,
          exif =
              PreservedExifMetadata(
                  orientation = request.fallbackExif?.orientation ?: 1,
                  rotationDegrees = 90,
                  dateTimeOriginal = "2025:12:12 11:41:19",
                  focalLengthMm = request.fallbackExif?.focalLengthMm?.toDouble(),
                  apertureFNumber = request.fallbackExif?.apertureFNumber?.toDouble(),
                  iso = 100,
                  exposureTimeSec = 0.01,
                  make = request.fallbackExif?.make,
                  model = request.fallbackExif?.model,
                  lensModel = request.fallbackExif?.lensModel,
                  software = "Shutterly",
              ),
          captureGroupId = request.captureGroupId,
      )
    }

    override suspend fun savePhotoPair(
        primaryRequest: PhotoSaveRequest,
        rawRequest: PhotoSaveRequest,
    ): Pair<SavedPhotoMedia, SavedPhotoMedia> {
      savedPairs.add(primaryRequest to rawRequest)
      return super.savePhotoPair(primaryRequest, rawRequest)
    }

    override suspend fun saveRecordedVideo(request: VideoSaveRequest): SavedVideoMedia {
      savedVideoRequests.add(request)
      return SavedVideoMedia(
          mediaUri = "content://media/external/video/media/202",
          displayName = "SHT_VID_202.mp4",
          relativePath = request.relativePath,
          mimeType = request.mimeType,
          fileSizeBytes = request.sourceFile.length().coerceAtLeast(4096L),
          width = 1920,
          height = 1080,
          durationMs = request.durationMs,
          hasAudio = request.hasAudio,
          recordedAtMs = request.recordedAtMs,
          thumbnailUri = "file:///cache/thumbnails/SHT_VID_202_thumb.jpg",
          thumbnailWidth = 360,
          thumbnailHeight = 202,
      )
    }
  }

  private class FakeJpegAspectCropper : JpegAspectCropper {
    val requestedAspectRatios = mutableListOf<String>()

    override fun cropToAspectRatioIfNeeded(
        sourceFile: File,
        targetAspectRatio: String,
        fallbackWidth: Int,
        fallbackHeight: Int,
    ): CroppedJpegResult {
      requestedAspectRatios.add(targetAspectRatio)
      return if (targetAspectRatio == "1:1") {
        val cropped = File(sourceFile.parentFile, "${sourceFile.nameWithoutExtension}_cropped.jpg")
        cropped.writeBytes(sourceFile.readBytes())
        CroppedJpegResult(file = cropped, width = 3060, height = 3060, wasCropped = true)
      } else {
        CroppedJpegResult(
            file = sourceFile,
            width = fallbackWidth,
            height = fallbackHeight,
            wasCropped = false,
        )
      }
    }
  }

  private class FakeHeifStillEncoder : HeifStillEncoder {
    var encodeCount = 0

    override fun encodeJpegToHeif(
        sourceJpegFile: File,
        targetHeifFile: File,
        quality: Int,
    ): HeifEncodeResult {
      encodeCount += 1
      targetHeifFile.parentFile?.mkdirs()
      targetHeifFile.writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
      return HeifEncodeResult(
          file = targetHeifFile,
          width = 4080,
          height = 3060,
          fileSizeBytes = targetHeifFile.length(),
      )
    }
  }

  private class GatedBurstMediaRepository : MediaRepository {
    var nextGate: CompletableDeferred<Unit>? = null
    private val delegate = FakeMediaRepository()

    override suspend fun saveCapturedPhoto(request: PhotoSaveRequest): SavedPhotoMedia {
      nextGate?.await()
      return delegate.saveCapturedPhoto(request)
    }

    override suspend fun saveRecordedVideo(request: VideoSaveRequest): SavedVideoMedia =
        delegate.saveRecordedVideo(request)
  }
}
