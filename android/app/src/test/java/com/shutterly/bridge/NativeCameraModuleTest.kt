package com.shutterly.bridge

import android.app.Activity
import androidx.activity.ComponentActivity
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.ReadableType
import com.facebook.react.bridge.WritableMap
import com.shutterly.bridge.camera.CameraCapabilityMapper
import com.shutterly.camera.AudioInputType
import com.shutterly.camera.AudioInputsSnapshot
import com.shutterly.camera.BurstCaptureEvent
import com.shutterly.camera.BurstCaptureOptions
import com.shutterly.camera.BurstCaptureResult
import com.shutterly.camera.BurstCaptureState
import com.shutterly.camera.BurstCaptureStatus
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
import com.shutterly.camera.CameraWhiteBalanceMode
import com.shutterly.camera.CameraZoomState
import com.shutterly.camera.CapturePhotoOptions
import com.shutterly.camera.FocusPeakingColor
import com.shutterly.camera.FocusStateChangedEvent
import com.shutterly.camera.HistogramUpdatedEvent
import com.shutterly.camera.ManualLensOptions
import com.shutterly.camera.MonitoringConfigPatch
import com.shutterly.camera.MonitoringStatus
import com.shutterly.camera.PhotoCaptureResult
import com.shutterly.camera.ProControlMode
import com.shutterly.camera.ProControlState
import com.shutterly.camera.ProControlsPatch
import com.shutterly.camera.ProTelemetryEvent
import com.shutterly.camera.ResolvedVideoConfig
import com.shutterly.camera.ShutterEvent
import com.shutterly.camera.SmokeCaptureResult
import com.shutterly.camera.StartVideoRecordingOptions
import com.shutterly.camera.StillCaptureConfig
import com.shutterly.camera.StillCaptureConfigPatch
import com.shutterly.camera.StillCaptureFormat
import com.shutterly.camera.VideoBitrateTier
import com.shutterly.camera.VideoCodec
import com.shutterly.camera.VideoConfigPatch
import com.shutterly.camera.VideoHdrMode
import com.shutterly.camera.VideoRecordingEvent
import com.shutterly.camera.VideoRecordingResult
import com.shutterly.camera.VideoRecordingStatus
import com.shutterly.camera.CameraVideoRecordingState
import com.shutterly.camera.VideoResolutionPreset
import com.shutterly.camera.VideoStabilizationMode
import com.shutterly.camera.ZoomChangedEvent
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import com.shutterly.camera.capabilities.SizeInfo
import com.shutterly.media.CameraPreferences
import com.shutterly.media.CameraPreferencesPatch
import com.shutterly.media.CameraPreferencesRepository
import com.shutterly.media.PreservedExifMetadata
import com.shutterly.media.ProPresetCameraSettings
import com.shutterly.media.ProPresetVideoSettings
import com.shutterly.media.ProPresetsRepository
import com.shutterly.media.ProShootingPreset
import com.shutterly.media.SaveProPresetRequest
import io.mockk.coEvery
import io.mockk.coVerifyOrder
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

    val module =
        NativeCameraModule(
            reactContext,
            sessionManager,
            mapper,
            dispatcher,
            preferencesRepository = createPreferencesRepoMock(),
        )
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

    val module =
        NativeCameraModule(
            reactContext,
            sessionManager,
            mapper,
            dispatcher,
            preferencesRepository = createPreferencesRepoMock(),
        )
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

        val module =
        NativeCameraModule(
            reactContext,
            sessionManager,
            mapper,
            dispatcher,
            preferencesRepository = createPreferencesRepoMock(),
        )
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

    val module =
        NativeCameraModule(
            reactContext,
            sessionManager,
            mapper,
            dispatcher,
            preferencesRepository = createPreferencesRepoMock(),
        )
    module.startPreview("0", "BACK", promise)
    module.captureSmokePhoto(promise)
    module.stopPreview(promise)
    advanceUntilIdle()

    verify(exactly = 2) { promise.resolve(previewMap) }
    verify(exactly = 1) { promise.resolve(captureMap) }
    module.invalidate()
  }

  @Test
  fun `queues start stop start lifecycle requests FIFO across asynchronous dispatch`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)
    val sessionManager = createSessionManagerMock()
    val mapper = mockk<CameraCapabilityMapper>()
    val promise = mockk<Promise>(relaxed = true)
    val activity = mockk<ComponentActivity>(relaxed = true)
    val previewMap = mockk<WritableMap>()
    val previewStatus =
        CameraPreviewStatus(
            isPreviewActive = true,
            activeCameraId = "0",
            lensFacing = "BACK",
            hasAttachedSurface = true,
            hasBoundImageCapture = true,
        )

    every { reactContext.currentActivity } returns activity
    coEvery { sessionManager.startPreview(any(), any(), any()) } returns previewStatus
    coEvery { sessionManager.stopPreview() } returns previewStatus.copy(isPreviewActive = false)
    every { mapper.toWritableMap(any<CameraPreviewStatus>()) } returns previewMap

    val module =
        NativeCameraModule(
            reactContext,
            sessionManager,
            mapper,
            dispatcher,
            preferencesRepository = createPreferencesRepoMock(),
        )
    // Enqueue all three synchronously before letting the background dispatcher drain.
    module.startPreview(null, "BACK", promise)
    module.stopPreview(promise)
    module.startPreview(null, "FRONT", promise)
    advanceUntilIdle()

    coVerifyOrder {
      sessionManager.startPreview(any(), null, "BACK")
      sessionManager.stopPreview()
      sessionManager.startPreview(any(), null, "FRONT")
    }
    verify(exactly = 3) { promise.resolve(previewMap) }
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

    val module =
        NativeCameraModule(
            reactContext,
            sessionManager,
            mapper,
            dispatcher,
            preferencesRepository = createPreferencesRepoMock(),
        )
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
        val shutterEvent =
            ShutterEvent(
                cameraId = "0",
                lensFacing = "BACK",
                aspectRatio = "4:3",
                flashMode = "OFF",
                timestampMs = 4L,
            )
        val shutterMap = mockk<WritableMap>()
        every { mapper.toWritableMap(shutterEvent) } returns shutterMap
        listenerSlot.captured.onShutter(shutterEvent)

        verify(exactly = 1) { eventSink.emitCameraStateChanged(stateMap) }
        verify(exactly = 1) { eventSink.emitFocusStateChanged(focusMap) }
        verify(exactly = 1) { eventSink.emitZoomChanged(zoomMap) }
        verify(exactly = 1) { eventSink.emitShutter(shutterMap) }

        module.invalidate()
        assertTrue(unsubscribed)
      }

  @Test
  fun `capturePhoto, setAspectRatio, and preferences methods delegate and validate arguments`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val reactContext = mockk<ReactApplicationContext>(relaxed = true)
        val sessionManager = createSessionManagerMock()
        val mapper = mockk<CameraCapabilityMapper>()
        val prefsRepo = mockk<CameraPreferencesRepository>()
        val promise = mockk<Promise>(relaxed = true)

        val status =
            CameraPreviewStatus(
                isPreviewActive = true,
                activeCameraId = "0",
                lensFacing = "BACK",
                hasAttachedSurface = true,
                hasBoundImageCapture = true,
            )
        val photoResult =
            PhotoCaptureResult(
                mediaUri = "content://media/external/images/media/55",
                thumbnailUri = "file:///cache/thumbnails/SHT_55_thumb.jpg",
                thumbnailWidth = 360,
                thumbnailHeight = 360,
                displayName = "SHT_55.jpg",
                relativePath = "Pictures/Shutterly",
                fileSizeBytes = 2048L,
                width = 3060,
                height = 3060,
                captureDurationMs = 120L,
                capturedAtMs = 1765539679000L,
                cameraId = "0",
                lensFacing = "BACK",
                aspectRatio = "1:1",
                flashMode = CameraFlashMode.AUTO,
                exif = PreservedExifMetadata(orientation = 6, rotationDegrees = 90),
            )
        val prefs =
            CameraPreferences(
                activeCameraId = "0",
                lensFacing = "BACK",
                aspectRatio = "1:1",
                timerSeconds = 3,
                flashMode = "AUTO",
                gridEnabled = true,
                levelEnabled = false,
            )
        val statusMap = mockk<WritableMap>()
        val photoMap = mockk<WritableMap>()
        val prefsMap = mockk<WritableMap>()

        coEvery { sessionManager.setAspectRatio("1:1") } returns status
        coEvery {
          sessionManager.capturePhoto(
              CapturePhotoOptions(
                  aspectRatio = "1:1",
                  flashMode = CameraFlashMode.AUTO,
                  rotationDegrees = 90,
              ),
              any(),
          )
        } returns photoResult
        coEvery { prefsRepo.getPreferences() } returns prefs
        coEvery {
          prefsRepo.updatePreferences(
              CameraPreferencesPatch(aspectRatio = "1:1", timerSeconds = 3, gridEnabled = true),
          )
        } returns prefs

        every { mapper.toWritableMap(status) } returns statusMap
        every { mapper.toWritableMap(photoResult) } returns photoMap
        every { mapper.toWritableMap(prefs) } returns prefsMap

        val captureOptionsMap =
            mockReadableMap(
                strings = mapOf("aspectRatio" to "1:1", "flashMode" to "auto"),
                numbers = mapOf("rotationDegrees" to 90.0),
            )
        val patchMap =
            mockReadableMap(
                strings = mapOf("aspectRatio" to "1:1"),
                numbers = mapOf("timerSeconds" to 3.0),
                booleans = mapOf("gridEnabled" to true),
            )
        val invalidPatchMap = mockReadableMap(numbers = mapOf("timerSeconds" to 7.0))

        val module =
            NativeCameraModule(
                reactContext = reactContext,
                sessionManager = sessionManager,
                mapper = mapper,
                dispatcher = dispatcher,
                preferencesRepository = prefsRepo,
            )
        module.setAspectRatio("1:1", promise)
        module.capturePhoto(captureOptionsMap, promise)
        module.getCameraPreferences(promise)
        module.updateCameraPreferences(patchMap, promise)
        module.setAspectRatio("21:9", promise)
        module.updateCameraPreferences(invalidPatchMap, promise)
        advanceUntilIdle()

        verify(exactly = 1) { promise.resolve(statusMap) }
        verify(exactly = 1) { promise.resolve(photoMap) }
        verify(exactly = 2) { promise.resolve(prefsMap) }
        verify(exactly = 1) {
          promise.reject(NativeCameraModule.ERROR_INVALID_ARGUMENT, any<String>())
          promise.reject(NativeCameraModule.ERROR_INVALID_ARGUMENT, any<String>(), any<Throwable>())
        }
        module.invalidate()
      }

  @Test
  fun `video recording methods delegate, validate arguments, and forward VideoRecordingEvent`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val reactContext = mockk<ReactApplicationContext>(relaxed = true)
        val sessionManager = mockk<CameraSessionManager>()
        val mapper = mockk<CameraCapabilityMapper>()
        val eventSink = mockk<CameraBridgeEventSink>(relaxed = true)
        val listenerSlot = slot<CameraSessionEventListener>()
        val promise = mockk<Promise>(relaxed = true)

        every { sessionManager.addEventListener(capture(listenerSlot)) } returns {}

        val recordingStatus =
            VideoRecordingStatus(
                state = CameraVideoRecordingState.RECORDING,
                cameraId = "0",
                lensFacing = "BACK",
                isRecording = true,
                isPaused = false,
                hasAudio = false,
                audioPermissionGranted = false,
                mutedFallback = true,
                elapsedDurationMs = 1200L,
                bytesWritten = 500_000L,
            )
        val recordingResult =
            VideoRecordingResult(
                mediaUri = "content://media/external/video/media/99",
                thumbnailUri = "file:///cache/thumbnails/SHT_99_thumb.jpg",
                thumbnailWidth = 360,
                thumbnailHeight = 202,
                displayName = "SHT_99.mp4",
                relativePath = "Movies/Shutterly",
                fileSizeBytes = 1_500_000L,
                width = 1920,
                height = 1080,
                durationMs = 3200L,
                hasAudio = false,
                audioPermissionGranted = false,
                mutedFallback = true,
                recordedAtMs = 1_765_539_679_000L,
                cameraId = "0",
                lensFacing = "BACK",
            )
        val videoEvent =
            VideoRecordingEvent(
                state = CameraVideoRecordingState.RECORDING,
                cameraId = "0",
                lensFacing = "BACK",
                isRecording = true,
                isPaused = false,
                hasAudio = false,
                audioPermissionGranted = false,
                mutedFallback = true,
                elapsedDurationMs = 1200L,
                bytesWritten = 500_000L,
                timestampMs = 55L,
            )

        val statusMap = mockk<WritableMap>()
        val resultMap = mockk<WritableMap>()
        val eventMap = mockk<WritableMap>()

        coEvery {
          sessionManager.startRecording(
              StartVideoRecordingOptions(enableAudio = false, rotationDegrees = 90),
          )
        } returns recordingStatus
        coEvery { sessionManager.pauseRecording() } returns
            recordingStatus.copy(state = CameraVideoRecordingState.PAUSED, isPaused = true)
        coEvery { sessionManager.resumeRecording() } returns recordingStatus
        coEvery { sessionManager.stopRecording() } returns recordingResult
        every { sessionManager.getRecordingStatus() } returns recordingStatus
        every { mapper.toWritableMap(any<VideoRecordingStatus>()) } returns statusMap
        every { mapper.toWritableMap(recordingResult) } returns resultMap
        every { mapper.toWritableMap(videoEvent) } returns eventMap

        val module =
            NativeCameraModule(
                reactContext = reactContext,
                sessionManager = sessionManager,
                mapper = mapper,
                dispatcher = dispatcher,
                eventSink = eventSink,
                preferencesRepository = createPreferencesRepoMock(),
            )

        val startOptions =
            mockReadableMap(
                numbers = mapOf("rotationDegrees" to 90.0),
                booleans = mapOf("enableAudio" to false),
            )
        val invalidOptions = mockReadableMap(numbers = mapOf("rotationDegrees" to Double.NaN))

        module.startRecording(startOptions, promise)
        module.pauseRecording(promise)
        module.resumeRecording(promise)
        module.getRecordingStatus(promise)
        module.stopRecording(promise)
        module.startRecording(invalidOptions, promise)
        listenerSlot.captured.onVideoRecordingEvent(videoEvent)
        advanceUntilIdle()

        verify(exactly = 4) { promise.resolve(statusMap) }
        verify(exactly = 1) { promise.resolve(resultMap) }
        verify(exactly = 1) {
          promise.reject(NativeCameraModule.ERROR_INVALID_ARGUMENT, any<String>(), any<Throwable>())
        }
        verify(exactly = 1) { eventSink.emitVideoRecordingEvent(eventMap) }
        module.invalidate()
      }

  @Test
  fun `Pro control commands, manual lens selection, and onProTelemetryChanged delegate and validate`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val reactContext = mockk<ReactApplicationContext>(relaxed = true)
        val activity = mockk<ComponentActivity>(relaxed = true)
        val sessionManager = mockk<CameraSessionManager>()
        val listenerSlot = slot<CameraSessionEventListener>()
        every { sessionManager.addEventListener(capture(listenerSlot)) } returns {}
        every { reactContext.currentActivity } returns activity

        val mapper = mockk<CameraCapabilityMapper>()
        val eventSink = mockk<CameraBridgeEventSink>(relaxed = true)
        val promise = mockk<Promise>(relaxed = true)

        val proState =
            ProControlState(
                cameraId = "0",
                isoMode = ProControlMode.MANUAL,
                manualIso = 400,
                wbMode = CameraWhiteBalanceMode.DAYLIGHT,
                aeLocked = true,
                activePhysicalCameraId = "5",
            )
        val lensStatus =
            CameraPreviewStatus(
                isPreviewActive = true,
                activeCameraId = "0",
                lensFacing = "BACK",
                hasAttachedSurface = true,
                hasBoundImageCapture = true,
            )
        val telemetryEvent =
            ProTelemetryEvent(
                cameraId = "0",
                activePhysicalCameraId = "5",
                iso = 400,
                shutterSpeedNs = 10_000_000L,
                afLocked = false,
                aeLocked = true,
                timestampMs = 88L,
            )

        val proMap = mockk<WritableMap>()
        val lensMap = mockk<WritableMap>()
        val telemetryMap = mockk<WritableMap>()

        every { sessionManager.getProControlState() } returns proState
        coEvery {
          sessionManager.setProControls(
              ProControlsPatch(
                  isoMode = ProControlMode.MANUAL,
                  manualIso = 400,
                  wbMode = CameraWhiteBalanceMode.DAYLIGHT,
                  aeLocked = true,
              ),
          )
        } returns proState
        coEvery { sessionManager.resetProControls() } returns ProControlState(cameraId = "0")
        coEvery {
          sessionManager.selectManualLens(activity, ManualLensOptions(cameraId = "0", zoomRatio = 3.0f))
        } returns lensStatus
        every { mapper.toWritableMap(any<ProControlState>()) } returns proMap
        every { mapper.toWritableMap(lensStatus) } returns lensMap
        every { mapper.toWritableMap(telemetryEvent) } returns telemetryMap

        val module =
            NativeCameraModule(
                reactContext = reactContext,
                sessionManager = sessionManager,
                mapper = mapper,
                dispatcher = dispatcher,
                eventSink = eventSink,
                preferencesRepository = createPreferencesRepoMock(),
            )

        module.getProControlState(promise)
        module.setProControls(
            mockReadableMap(
                strings = mapOf("isoMode" to "MANUAL", "wbMode" to "DAYLIGHT"),
                numbers = mapOf("manualIso" to 400.0),
                booleans = mapOf("aeLocked" to true),
            ),
            promise,
        )
        module.resetProControls(promise)
        module.selectManualLens(
            mockReadableMap(strings = mapOf("cameraId" to "0"), numbers = mapOf("zoomRatio" to 3.0)),
            promise,
        )
        module.setProControls(mockReadableMap(numbers = mapOf("manualIso" to -10.0)), promise)
        module.selectManualLens(mockReadableMap(strings = mapOf("cameraId" to " ")), promise)
        listenerSlot.captured.onProTelemetryChanged(telemetryEvent)
        advanceUntilIdle()

        verify(exactly = 3) { promise.resolve(proMap) }
        verify(exactly = 1) { promise.resolve(lensMap) }
        verify(exactly = 2) {
          promise.reject(NativeCameraModule.ERROR_INVALID_ARGUMENT, any<String>(), any<Throwable>())
        }
        verify(exactly = 1) { eventSink.emitProTelemetryChanged(telemetryMap) }
        module.invalidate()
      }

  @Test
  fun `still capture config and burst commands delegate, validate, and emit onBurstCaptureEvent`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val reactContext = mockk<ReactApplicationContext>(relaxed = true)
        val sessionManager = mockk<CameraSessionManager>()
        val listenerSlot = slot<CameraSessionEventListener>()
        every { sessionManager.addEventListener(capture(listenerSlot)) } returns {}

        val mapper = mockk<CameraCapabilityMapper>()
        val eventSink = mockk<CameraBridgeEventSink>(relaxed = true)
        val promise = mockk<Promise>(relaxed = true)

        val stillCfg =
            StillCaptureConfig(
                format = StillCaptureFormat.JPEG_RAW,
                proPhotoMode = true,
                targetResolution = SizeInfo(4080, 3060, 12.48),
                aspectRatio = "4:3",
            )
        val burstStatus =
            BurstCaptureStatus(
                burstId = "burst_1",
                state = BurstCaptureState.CAPTURING,
                cameraId = "0",
                lensFacing = "BACK",
                captureFormat = StillCaptureFormat.JPEG,
                isActive = true,
                framesCaptured = 3,
                framesSaved = 2,
                maxFrames = 10,
            )
        val burstResult =
            BurstCaptureResult(
                burstId = "burst_1",
                state = BurstCaptureState.COMPLETED,
                cameraId = "0",
                lensFacing = "BACK",
                captureFormat = StillCaptureFormat.JPEG,
                framesRequested = 10,
                framesCaptured = 10,
                framesSaved = 10,
                failedFrames = 0,
                durationMs = 950L,
                items = emptyList(),
            )
        val burstEvent =
            BurstCaptureEvent(
                burstId = "burst_1",
                state = BurstCaptureState.CAPTURING,
                cameraId = "0",
                lensFacing = "BACK",
                captureFormat = StillCaptureFormat.JPEG,
                isActive = true,
                framesCaptured = 3,
                framesSaved = 2,
                failedFrames = 0,
                inFlightCaptures = 1,
                inFlightSaves = 1,
                maxFrames = 10,
                timestampMs = 555L,
            )

        val cfgMap = mockk<WritableMap>()
        val statusMap = mockk<WritableMap>()
        val resultMap = mockk<WritableMap>()
        val eventMap = mockk<WritableMap>()

        every { sessionManager.getStillCaptureConfig() } returns stillCfg
        coEvery {
          sessionManager.setStillCaptureConfig(
              StillCaptureConfigPatch(
                  format = StillCaptureFormat.JPEG_RAW,
                  proPhotoMode = true,
                  targetResolution = SizeInfo(4080, 3060, 12.48),
              ),
          )
        } returns stillCfg
        coEvery {
          sessionManager.startBurstCapture(
              BurstCaptureOptions(maxFrames = 10, format = StillCaptureFormat.JPEG),
          )
        } returns burstStatus
        coEvery { sessionManager.stopBurstCapture() } returns burstResult
        every { sessionManager.getBurstCaptureStatus() } returns burstStatus
        every { mapper.toWritableMap(stillCfg) } returns cfgMap
        every { mapper.toWritableMap(burstStatus) } returns statusMap
        every { mapper.toWritableMap(burstResult) } returns resultMap
        every { mapper.toWritableMap(burstEvent) } returns eventMap

        val module =
            NativeCameraModule(
                reactContext = reactContext,
                sessionManager = sessionManager,
                mapper = mapper,
                dispatcher = dispatcher,
                eventSink = eventSink,
                preferencesRepository = createPreferencesRepoMock(),
            )

        val resMap = mockReadableMap(numbers = mapOf("width" to 4080.0, "height" to 3060.0))
        module.getStillCaptureConfig(promise)
        module.setStillCaptureConfig(
            mockReadableMap(
                strings = mapOf("format" to "JPEG_RAW"),
                booleans = mapOf("proPhotoMode" to true),
                maps = mapOf("targetResolution" to resMap),
            ),
            promise,
        )
        module.startBurstCapture(
            mockReadableMap(strings = mapOf("format" to "JPEG"), numbers = mapOf("maxFrames" to 10.0)),
            promise,
        )
        module.getBurstCaptureStatus(promise)
        module.stopBurstCapture(promise)
        module.setStillCaptureConfig(mockReadableMap(strings = mapOf("format" to "BMP")), promise)
        module.startBurstCapture(mockReadableMap(numbers = mapOf("maxFrames" to 0.0)), promise)
        listenerSlot.captured.onBurstCaptureEvent(burstEvent)
        advanceUntilIdle()

        verify(exactly = 2) { promise.resolve(cfgMap) }
        verify(exactly = 2) { promise.resolve(statusMap) }
        verify(exactly = 1) { promise.resolve(resultMap) }
        verify(exactly = 2) {
          promise.reject(NativeCameraModule.ERROR_INVALID_ARGUMENT, any<String>(), any<Throwable>())
        }
        verify(exactly = 1) { eventSink.emitBurstCaptureEvent(eventMap) }
        module.invalidate()
      }

  @Test
  fun `monitoring commands validate arguments, delegate to sessionManager, and forward histogram events`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val reactContext = mockk<ReactApplicationContext>(relaxed = true)
        val sessionManager = mockk<CameraSessionManager>()
        val listenerSlot = slot<CameraSessionEventListener>()
        every { sessionManager.addEventListener(capture(listenerSlot)) } returns {}

        val mapper = mockk<CameraCapabilityMapper>()
        val eventSink = mockk<CameraBridgeEventSink>(relaxed = true)
        val promise = mockk<Promise>(relaxed = true)

        val status =
            MonitoringStatus(
                histogramEnabled = true,
                rgbHistogramEnabled = false,
                focusPeakingEnabled = true,
                focusPeakingActive = true,
                focusPeakingColor = FocusPeakingColor.GREEN,
                focusPeakingSensitivity = 0.6f,
                zebraEnabled = true,
                zebraThreshold = 0.95f,
                isAnalyzerAttached = true,
                isFixedFocus = false,
            )
        val histEvent =
            HistogramUpdatedEvent(
                cameraId = "0",
                bins = List(64) { 0.5 },
                meanLuminance = 0.5,
                shadowClippingRatio = 0.0,
                highlightClippingRatio = 0.0,
                sampleCount = 1000,
                timestampMs = 456L,
            )

        val statusMap = mockk<WritableMap>()
        val histMap = mockk<WritableMap>()

        every { sessionManager.getMonitoringConfig() } returns status
        coEvery {
          sessionManager.setMonitoringConfig(
              MonitoringConfigPatch(
                  histogramEnabled = true,
                  focusPeakingEnabled = true,
                  focusPeakingColor = FocusPeakingColor.GREEN,
                  focusPeakingSensitivity = 0.6f,
                  zebraEnabled = true,
                  zebraThreshold = 0.95f,
              ),
          )
        } returns status
        coEvery { sessionManager.resetMonitoringConfig() } returns MonitoringStatus()
        every { mapper.toWritableMap(any<MonitoringStatus>()) } returns statusMap
        every { mapper.toWritableMap(histEvent) } returns histMap

        val module =
            NativeCameraModule(
                reactContext = reactContext,
                sessionManager = sessionManager,
                mapper = mapper,
                dispatcher = dispatcher,
                eventSink = eventSink,
                preferencesRepository = createPreferencesRepoMock(),
            )

        module.getMonitoringConfig(promise)
        module.setMonitoringConfig(
            mockReadableMap(
                strings = mapOf("focusPeakingColor" to "GREEN"),
                numbers = mapOf("focusPeakingSensitivity" to 0.6, "zebraThreshold" to 0.95),
                booleans =
                    mapOf(
                        "histogramEnabled" to true,
                        "focusPeakingEnabled" to true,
                        "zebraEnabled" to true,
                    ),
            ),
            promise,
        )
        module.resetMonitoringConfig(promise)
        module.setMonitoringConfig(
            mockReadableMap(strings = mapOf("focusPeakingColor" to "PURPLE")),
            promise,
        )
        module.setMonitoringConfig(
            mockReadableMap(numbers = mapOf("zebraThreshold" to Double.NaN)),
            promise,
        )
        listenerSlot.captured.onHistogramUpdated(histEvent)
        advanceUntilIdle()

        verify(exactly = 3) { promise.resolve(statusMap) }
        verify(exactly = 2) {
          promise.reject(NativeCameraModule.ERROR_INVALID_ARGUMENT, any<String>(), any<Throwable>())
        }
        verify(exactly = 1) { eventSink.emitHistogramUpdated(histMap) }
        module.invalidate()
      }

  @Test
  fun `video config, audio input routing, and Pro presets commands validate, delegate, and emit audio events`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val reactContext = mockk<ReactApplicationContext>(relaxed = true)
        val sessionManager = mockk<CameraSessionManager>()
        val listenerSlot = slot<CameraSessionEventListener>()
        every { sessionManager.addEventListener(capture(listenerSlot)) } returns {}

        val mapper = mockk<CameraCapabilityMapper>()
        val eventSink = mockk<CameraBridgeEventSink>(relaxed = true)
        val presetsRepo = mockk<ProPresetsRepository>()
        val promise = mockk<Promise>(relaxed = true)

        val videoCfg =
            ResolvedVideoConfig(
                cameraId = "0",
                resolution = VideoResolutionPreset.UHD_4K,
                fps = 60,
                stabilizationMode = VideoStabilizationMode.OIS_EIS,
                codec = VideoCodec.HEVC,
                bitrateTier = VideoBitrateTier.HIGH,
                hdrMode = VideoHdrMode.HLG10,
                audioInputId = "device_42",
            )
        val audioSnapshot =
            AudioInputsSnapshot(
                devices = emptyList(),
                selectedInputId = "device_42",
                activeInputId = "device_42",
                activeInputType = AudioInputType.USB,
                activeInputName = "USB Mic",
                hasExternalMic = true,
                fallbackToBuiltin = false,
                timestampMs = 777L,
            )
        val preset =
            ProShootingPreset(
                id = "preset_1",
                name = "Studio 4K",
                createdAtMs = 1L,
                updatedAtMs = 2L,
                cameraSettings = ProPresetCameraSettings(cameraId = "0"),
                videoSettings = ProPresetVideoSettings(resolution = "4K", fps = 60),
            )

        val videoMap = mockk<WritableMap>()
        val audioMap = mockk<WritableMap>()
        val presetMap = mockk<WritableMap>()
        val presetsArr = mockk<com.facebook.react.bridge.WritableArray>()

        every { sessionManager.getVideoConfig() } returns videoCfg
        coEvery {
          sessionManager.setVideoConfig(
              VideoConfigPatch(
                  resolution = VideoResolutionPreset.UHD_4K,
                  fps = 60,
                  stabilizationMode = VideoStabilizationMode.OIS_EIS,
                  codec = VideoCodec.HEVC,
                  bitrateTier = VideoBitrateTier.HIGH,
                  hdrMode = VideoHdrMode.HLG10,
              ),
          )
        } returns videoCfg
        coEvery { sessionManager.resetVideoConfig() } returns videoCfg
        every { sessionManager.getAudioInputs() } returns audioSnapshot
        every { sessionManager.setPreferredAudioInput("device_42") } returns audioSnapshot
        every { sessionManager.capturePresetSnapshot() } returns
            (ProPresetCameraSettings(cameraId = "0") to ProPresetVideoSettings())
        coEvery { presetsRepo.listPresets() } returns listOf(preset)
        coEvery { presetsRepo.savePreset(any<SaveProPresetRequest>()) } returns preset
        coEvery { presetsRepo.renamePreset("preset_1", "Renamed") } returns preset
        coEvery { presetsRepo.deletePreset("preset_1") } returns true

        every { mapper.toWritableMap(videoCfg) } returns videoMap
        every { mapper.toWritableMap(audioSnapshot) } returns audioMap
        every { mapper.toWritableMap(preset) } returns presetMap
        every { mapper.toWritableArray(listOf(preset)) } returns presetsArr

        val module =
            NativeCameraModule(
                reactContext = reactContext,
                sessionManager = sessionManager,
                mapper = mapper,
                dispatcher = dispatcher,
                eventSink = eventSink,
                preferencesRepository = createPreferencesRepoMock(),
                proPresetsRepository = presetsRepo,
            )

        module.getVideoConfig(promise)
        module.setVideoConfig(
            mockReadableMap(
                strings =
                    mapOf(
                        "resolution" to "4K",
                        "stabilizationMode" to "OIS_EIS",
                        "codec" to "HEVC",
                        "bitrateTier" to "HIGH",
                        "hdrMode" to "HLG10",
                    ),
                numbers = mapOf("fps" to 60.0),
            ),
            promise,
        )
        module.resetVideoConfig(promise)
        module.getAudioInputs(promise)
        module.setPreferredAudioInput("device_42", promise)
        module.getProPresets(promise)
        module.saveCurrentAsProPreset("Studio 4K", promise)
        module.renameProPreset("preset_1", "Renamed", promise)
        module.deleteProPreset("preset_1", promise)

        // Invalid video codec rejects with E_CAMERA_INVALID_ARGUMENT
        module.setVideoConfig(mockReadableMap(strings = mapOf("codec" to "VP8")), promise)
        listenerSlot.captured.onAudioInputsChanged(audioSnapshot)
        advanceUntilIdle()

        verify(exactly = 3) { promise.resolve(videoMap) }
        verify(exactly = 2) { promise.resolve(audioMap) }
        verify(exactly = 1) { promise.resolve(presetsArr) }
        verify(exactly = 2) { promise.resolve(presetMap) }
        verify(exactly = 1) { promise.resolve(true) }
        verify(exactly = 1) {
          promise.reject(NativeCameraModule.ERROR_INVALID_ARGUMENT, any<String>(), any<Throwable>())
        }
        verify(exactly = 1) { eventSink.emitAudioInputsChanged(audioMap) }
        module.invalidate()
      }

  private fun createSessionManagerMock(): CameraSessionManager {
    val sessionManager = mockk<CameraSessionManager>()
    every { sessionManager.addEventListener(any()) } returns {}
    return sessionManager
  }

  private fun createPreferencesRepoMock(): CameraPreferencesRepository =
      mockk<CameraPreferencesRepository>(relaxed = true)

  private fun mockReadableMap(
      strings: Map<String, String> = emptyMap(),
      numbers: Map<String, Double> = emptyMap(),
      booleans: Map<String, Boolean> = emptyMap(),
      maps: Map<String, ReadableMap> = emptyMap(),
  ): ReadableMap {
    val map = mockk<ReadableMap>()
    every { map.hasKey(any()) } answers {
      val key = firstArg<String>()
      strings.containsKey(key) ||
          numbers.containsKey(key) ||
          booleans.containsKey(key) ||
          maps.containsKey(key)
    }
    every { map.isNull(any()) } returns false
    every { map.getType(any()) } answers {
      when (firstArg<String>()) {
        in strings -> ReadableType.String
        in numbers -> ReadableType.Number
        in booleans -> ReadableType.Boolean
        in maps -> ReadableType.Map
        else -> ReadableType.Null
      }
    }
    every { map.getString(any()) } answers { strings[firstArg()] }
    every { map.getDouble(any()) } answers { numbers.getValue(firstArg()) }
    every { map.getBoolean(any()) } answers { booleans.getValue(firstArg()) }
    every { map.getMap(any()) } answers { maps[firstArg()] }
    return map
  }
}
