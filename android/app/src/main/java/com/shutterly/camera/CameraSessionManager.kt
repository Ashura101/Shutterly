package com.shutterly.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.Surface
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import com.shutterly.camera.capabilities.CameraCapabilityRegistry
import com.shutterly.camera.capabilities.FloatRangeInfo
import com.shutterly.camera.capabilities.IntRangeInfo
import com.shutterly.camera.capabilities.SizeInfo
import com.shutterly.media.CapturedPhotoExifMetadata
import com.shutterly.media.ExifMetadataPreserver
import com.shutterly.media.MediaRepository
import com.shutterly.media.MediaStoreMediaRepository
import com.shutterly.media.PhotoSaveRequest
import com.shutterly.media.ProPresetCameraSettings
import com.shutterly.media.ProPresetVideoSettings
import com.shutterly.media.VideoSaveRequest
import java.io.File
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Current camera session status exposed across the bridge. */
data class CameraPreviewStatus(
    val isPreviewActive: Boolean,
    val activeCameraId: String?,
    val lensFacing: String?,
    val hasAttachedSurface: Boolean,
    val hasBoundImageCapture: Boolean,
    val sessionState: String = if (isPreviewActive) "PREVIEWING" else "IDLE",
    val hasBoundVideoCapture: Boolean = false,
    val hasBoundImageAnalysis: Boolean = false,
    val activeCaptureFormat: String = StillCaptureFormat.JPEG.name,
    val isFullResStillMode: Boolean = false,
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
 * Single process-wide owner of camera hardware access ([android.hardware.camera2.CameraManager] and
 * CameraX [androidx.camera.lifecycle.ProcessCameraProvider]). All other packages must delegate
 * camera operations here.
 */
class CameraSessionManager internal constructor(
    private val appContext: Context,
    private val backend: CameraSessionBackend,
    val capabilityRegistry: CameraCapabilityRegistry = CameraCapabilityRegistry(),
    private val permissionChecker: () -> Boolean = {
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) ==
          PackageManager.PERMISSION_GRANTED
    },
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val recoveryDelaysMs: List<Long> = DEFAULT_RECOVERY_DELAYS_MS,
    private val eventThrottleMs: Long = DEFAULT_EVENT_THROTTLE_MS,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val defaultMeteringPointSource: PreviewMeteringPointSource =
        PreviewMeteringPointSource { x, y ->
          SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(x, y)
        },
    private val mediaRepository: MediaRepository = MediaStoreMediaRepository(appContext),
    private val jpegCropper: JpegAspectCropper = AndroidJpegAspectCropper(),
    private val displayRotationProvider: () -> Int = { resolveDefaultDisplayRotation(appContext) },
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
    private val audioPermissionChecker: () -> Boolean = {
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED
    },
    private val heifEncoder: HeifStillEncoder = AndroidHeifStillEncoder(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val histogramThrottleMs: Long = DEFAULT_HISTOGRAM_THROTTLE_MS,
    private val analyzerExecutor: Executor? = null,
    audioDeviceSource: AudioDeviceSource? = null,
) {

  private data class DesiredPreviewConfig(
      val lifecycleOwnerRef: WeakReference<LifecycleOwner>,
      val cameraId: String?,
      val lensFacing: String,
      val aspectRatio: String,
      val preferVideoOnFallback: Boolean = false,
      val streamBindingMode: StreamBindingMode = StreamBindingMode.PHOTO_AND_VIDEO,
      val stillOutputFormat: StillCaptureFormat = StillCaptureFormat.JPEG,
      val targetStillSize: SizeInfo? = null,
      val enableImageAnalysis: Boolean = false,
      val videoConfig: ResolvedVideoConfig = ResolvedVideoConfig(),
      val videoAudioSource: Int = MediaRecorder.AudioSource.CAMCORDER,
  )

  private class ActiveBurstTracker(
      val burstId: String,
      val cameraId: String,
      val lensFacing: String,
      val captureFormat: StillCaptureFormat,
      val aspectRatio: String,
      val rotationDegrees: Int,
      val flashMode: CameraFlashMode,
      val maxFrames: Int,
      val maxInFlightCaptures: Int,
      val maxInFlightSaves: Int,
      val startedAtMs: Long,
      val completionDeferred: CompletableDeferred<BurstCaptureResult> = CompletableDeferred(),
  ) {
    @Volatile var state: BurstCaptureState = BurstCaptureState.STARTING
    @Volatile var latestMediaUri: String? = null
    @Volatile var latestThumbnailUri: String? = null
    @Volatile var errorMessage: String? = null
    val stopRequested = AtomicBoolean(false)
    val framesCaptured = AtomicInteger(0)
    val framesSaved = AtomicInteger(0)
    val failedFrames = AtomicInteger(0)
    val inFlightCaptures = AtomicInteger(0)
    val inFlightSaves = AtomicInteger(0)
    val savedItems = ConcurrentHashMap<Int, PhotoCaptureResult>()
    var burstJob: Job? = null
  }

  private class ActiveRecordingTracker(
      val recordingId: Long,
      val cameraId: String,
      val lensFacing: String,
      val stagingFile: File,
      val recordedAtMs: Long,
      val hasAudio: Boolean,
      val audioPermissionGranted: Boolean,
      val mutedFallback: Boolean,
      val activeAudioInputId: String? = null,
      val activeAudioInputName: String? = null,
      val activeAudioInputType: String? = null,
      val audioFallbackToBuiltin: Boolean = false,
      val finalizeDeferred: CompletableDeferred<VideoRecordingResult> = CompletableDeferred(),
  ) {
    @Volatile var recordingHandle: ActiveVideoRecording? = null
    @Volatile var state: CameraVideoRecordingState = CameraVideoRecordingState.STARTING
    @Volatile var isPaused: Boolean = false
    @Volatile var elapsedDurationMs: Long = 0L
    @Volatile var bytesWritten: Long = 0L
    val stopInvoked = AtomicBoolean(false)
    val finalizeDispatched = AtomicBoolean(false)
  }

  private val sessionMutex = Mutex()
  private val scope = CoroutineScope(SupervisorJob() + defaultDispatcher)
  private val latestRequestId = AtomicLong(0L)
  private val latestZoomRequestId = AtomicLong(0L)
  private val latestFocusRequestId = AtomicLong(0L)
  private val latestRecordingId = AtomicLong(0L)
  private val latestProRequestId = AtomicLong(0L)
  private val latestCaptureGroupSeq = AtomicLong(0L)
  private val latestBurstSeq = AtomicLong(0L)
  private val eventListeners = CopyOnWriteArraySet<CameraSessionEventListener>()

  private val cameraStateThrottler =
      EventThrottler<CameraStateChangedEvent>(
          scope = scope,
          minIntervalMs = eventThrottleMs,
          clockMs = clockMs,
          areEquivalent = { a, b ->
            a.sessionState == b.sessionState &&
                a.isPreviewActive == b.isPreviewActive &&
                a.activeCameraId == b.activeCameraId &&
                a.lensFacing == b.lensFacing &&
                a.hasAttachedSurface == b.hasAttachedSurface &&
                a.hasBoundImageCapture == b.hasBoundImageCapture &&
                a.errorCode == b.errorCode &&
                a.errorMessage == b.errorMessage &&
                a.recoverable == b.recoverable &&
                a.recoveryAttempt == b.recoveryAttempt
          },
      ) { event ->
        eventListeners.forEach { it.onCameraStateChanged(event) }
      }

  private val focusStateThrottler =
      EventThrottler<FocusStateChangedEvent>(
          scope = scope,
          minIntervalMs = eventThrottleMs,
          clockMs = clockMs,
          areEquivalent = { a, b ->
            a.state != CameraFocusState.FOCUSING.name &&
                a.cameraId == b.cameraId &&
                a.state == b.state &&
                a.normalizedX == b.normalizedX &&
                a.normalizedY == b.normalizedY &&
                a.isFixedFocus == b.isFixedFocus &&
                a.isFocusSuccessful == b.isFocusSuccessful &&
                a.aeMetered == b.aeMetered
          },
      ) { event ->
        eventListeners.forEach { it.onFocusStateChanged(event) }
      }

  private val zoomThrottler =
      EventThrottler<ZoomChangedEvent>(
          scope = scope,
          minIntervalMs = eventThrottleMs,
          clockMs = clockMs,
          areEquivalent = { a, b ->
            a.cameraId == b.cameraId &&
                a.zoomRatio == b.zoomRatio &&
                a.linearZoom == b.linearZoom &&
                a.minZoomRatio == b.minZoomRatio &&
                a.maxZoomRatio == b.maxZoomRatio &&
                a.isFixedFocus == b.isFixedFocus
          },
      ) { event ->
        eventListeners.forEach { it.onZoomChanged(event) }
      }

  private val videoEventThrottler =
      EventThrottler<VideoRecordingEvent>(
          scope = scope,
          minIntervalMs = eventThrottleMs,
          clockMs = clockMs,
          areEquivalent = { a, b ->
            a.state == b.state &&
                a.cameraId == b.cameraId &&
                a.isRecording == b.isRecording &&
                a.isPaused == b.isPaused &&
                a.elapsedDurationMs == b.elapsedDurationMs &&
                a.bytesWritten == b.bytesWritten
          },
      ) { event ->
        eventListeners.forEach { it.onVideoRecordingEvent(event) }
      }

  private val proTelemetryThrottler =
      EventThrottler<ProTelemetryEvent>(
          scope = scope,
          minIntervalMs = eventThrottleMs,
          clockMs = clockMs,
          areEquivalent = { a, b ->
            a.cameraId == b.cameraId &&
                a.activePhysicalCameraId == b.activePhysicalCameraId &&
                a.iso == b.iso &&
                a.shutterSpeedNs == b.shutterSpeedNs &&
                a.focusDistanceDiopters == b.focusDistanceDiopters &&
                a.colorTemperature == b.colorTemperature &&
                a.afLocked == b.afLocked &&
                a.aeLocked == b.aeLocked &&
                a.isoMode == b.isoMode &&
                a.shutterMode == b.shutterMode &&
                a.focusMode == b.focusMode &&
                a.wbMode == b.wbMode &&
                a.isFixedFocus == b.isFixedFocus &&
                a.afState == b.afState &&
                a.aeState == b.aeState &&
                a.awbState == b.awbState
          },
      ) { event ->
        eventListeners.forEach { it.onProTelemetryChanged(event) }
      }

  private val burstEventThrottler =
      EventThrottler<BurstCaptureEvent>(
          scope = scope,
          minIntervalMs = eventThrottleMs,
          clockMs = clockMs,
          areEquivalent = { a, b ->
            a.burstId == b.burstId &&
                a.state == b.state &&
                a.framesCaptured == b.framesCaptured &&
                a.framesSaved == b.framesSaved &&
                a.failedFrames == b.failedFrames &&
                a.inFlightCaptures == b.inFlightCaptures &&
                a.inFlightSaves == b.inFlightSaves
          },
      ) { event ->
        eventListeners.forEach { it.onBurstCaptureEvent(event) }
      }

  private val histogramThrottler =
      EventThrottler<HistogramUpdatedEvent>(
          scope = scope,
          minIntervalMs = histogramThrottleMs,
          clockMs = clockMs,
          areEquivalent = { a, b ->
            a.cameraId == b.cameraId &&
                a.sampleCount == b.sampleCount &&
                a.bins == b.bins &&
                a.redBins == b.redBins &&
                a.greenBins == b.greenBins &&
                a.blueBins == b.blueBins
          },
      ) { event ->
        eventListeners.forEach { it.onHistogramUpdated(event) }
      }

  private val analyzerExecutorDelegate: Executor by lazy {
    analyzerExecutor
        ?: Executors.newSingleThreadExecutor { runnable ->
          Thread(runnable, "ShutterlyFrameAnalyzer").apply { isDaemon = true }
        }
  }
  private val monitoringProcessor = MonitoringFrameProcessor(clockMs = clockMs)
  private val monitoringOverlayGeneration = AtomicLong(0L)
  private val monitoringHistogramGeneration = AtomicLong(0L)

  private val audioInputMonitor =
      AudioInputMonitor(
          deviceSource = audioDeviceSource ?: AndroidAudioDeviceSource(appContext),
          clockMs = clockMs,
      )
  private val audioInputsThrottler =
      EventThrottler<AudioInputsSnapshot>(
          scope = scope,
          minIntervalMs = eventThrottleMs,
          clockMs = clockMs,
          areEquivalent = { a, b ->
            a.selectedInputId == b.selectedInputId &&
                a.activeInputId == b.activeInputId &&
                a.devices == b.devices
          },
      ) { snapshot ->
        eventListeners.forEach { it.onAudioInputsChanged(snapshot) }
      }
  @Volatile private var audioMonitorUnsubscribe: (() -> Unit)? = null

  private val stateMachine =
      CameraSessionStateMachine(
          onStateChanged = { state -> submitCameraStateEvent(state) },
      )

  val sessionState: StateFlow<CameraSessionState> = stateMachine.state

  @Volatile private var activeSession: BoundCameraSession? = null
  @Volatile private var activeRecording: ActiveRecordingTracker? = null
  @Volatile private var lastVideoRecordingStatus: VideoRecordingStatus? = null
  @Volatile private var activeBurst: ActiveBurstTracker? = null
  @Volatile private var lastBurstStatus: BurstCaptureStatus? = null
  @Volatile private var currentStillConfig: StillCaptureConfig = StillCaptureConfig()
  @Volatile private var surfaceProvider: Preview.SurfaceProvider? = null
  @Volatile private var meteringPointSource: PreviewMeteringPointSource? = null
  @Volatile private var activeCameraId: String? = null
  @Volatile private var activeLensFacing: String? = null
  @Volatile private var currentZoomRatio: Float = 1.0f
  @Volatile private var currentExposureIndex: Int = 0
  @Volatile private var currentFlashMode: CameraFlashMode = CameraFlashMode.OFF
  @Volatile private var currentAspectRatio: String = ASPECT_RATIO_4_3
  @Volatile private var desiredConfig: DesiredPreviewConfig? = null
  @Volatile private var isForegroundActive: Boolean = true
  @Volatile private var wasStoppedInBackground: Boolean = false
  @Volatile private var lastClosedInBackground: Boolean = false
  @Volatile private var recoveryAttemptCount: Int = 0
  @Volatile private var currentProControls: ProControlState = ProControlState()
  @Volatile private var latestLiveTelemetry: LiveCaptureTelemetry? = null
  @Volatile private var lockedFocusDistanceFallback: Float? = null
  @Volatile private var currentMonitoringConfig: MonitoringConfig = MonitoringConfig()
  @Volatile private var monitoringOverlaySink: MonitoringOverlaySink? = null
  @Volatile private var currentVideoConfig: VideoConfig = VideoConfig()
  @Volatile private var guidedFrameSink: CameraFrameSink? = null
  @Volatile private var guidedFrameBudget: FrameStreamBudget =
      FrameStreamBudget(FrameStreamBudget.DEFAULT_TARGET_FPS, clockMs)

  private var observedLifecycleOwnerRef: WeakReference<LifecycleOwner>? = null
  private var lifecycleUnsubscribe: (() -> Unit)? = null
  private var cameraStateUnsubscribe: (() -> Unit)? = null
  private var zoomStateUnsubscribe: (() -> Unit)? = null
  private var telemetryUnsubscribe: (() -> Unit)? = null
  private var recoveryJob: Job? = null

  /** Inspects all logical and physical cameras and populates [capabilityRegistry]. */
  suspend fun inspectCapabilities(forceRefresh: Boolean = true): CameraCapabilityMatrixSnapshot =
      withContext(defaultDispatcher) {
        capabilityRegistry.getOrInspect(forceRefresh = forceRefresh) {
          backend.inspectCapabilities()
        }
      }

  /** Returns the cached capability matrix or inspects once if not yet populated. */
  suspend fun ensureCapabilitiesCached(): CameraCapabilityMatrixSnapshot =
      inspectCapabilities(forceRefresh = false)

  /** Attaches the active Fabric PreviewView surface provider to any active or future Preview. */
  fun attachPreviewSurface(provider: Preview.SurfaceProvider) {
    surfaceProvider = provider
    activeSession?.setSurfaceProvider(provider)
    if (activeSession != null) {
      submitCameraStateEvent(stateMachine.current)
    }
  }

  /** Detaches a PreviewView surface provider when its native view unmounts. */
  fun detachPreviewSurface(provider: Preview.SurfaceProvider) {
    if (surfaceProvider === provider) {
      surfaceProvider = null
      activeSession?.setSurfaceProvider(null)
      if (activeSession != null) {
        submitCameraStateEvent(stateMachine.current)
      }
    }
  }

  /** Attaches a PreviewView-backed metering point factory for tap-to-focus coordinate mapping. */
  fun attachMeteringPointSource(source: PreviewMeteringPointSource) {
    meteringPointSource = source
  }

  /** Detaches the PreviewView metering point source when its view unmounts. */
  fun detachMeteringPointSource(source: PreviewMeteringPointSource) {
    if (meteringPointSource === source) {
      meteringPointSource = null
    }
  }

  /** Attaches the native preview overlay sink for Focus Peaking and Zebra warnings. */
  fun attachMonitoringOverlaySink(sink: MonitoringOverlaySink) {
    monitoringOverlaySink = sink
    if (!shouldRenderAnyOverlay()) {
      sink.clear()
    }
  }

  /** Detaches the native preview overlay sink when its view unmounts. */
  fun detachMonitoringOverlaySink(sink: MonitoringOverlaySink) {
    if (monitoringOverlaySink === sink) {
      sink.clear()
      monitoringOverlaySink = null
    }
  }

  /** Registers a listener for throttled state, focus, zoom, and audio input events; returns an unsubscribe fn. */
  fun addEventListener(listener: CameraSessionEventListener): () -> Unit {
    eventListeners.add(listener)
    ensureAudioMonitorActive()
    return {
      eventListeners.remove(listener)
      if (eventListeners.isEmpty() && activeSession == null) {
        stopAudioMonitor()
      }
    }
  }

  fun hasCameraPermission(): Boolean = permissionChecker()

  fun hasAudioPermission(): Boolean = audioPermissionChecker()

  fun getStatus(): CameraPreviewStatus {
    val state = stateMachine.current
    val session = activeSession
    val previewActive =
        session != null &&
            (state is CameraSessionState.Previewing ||
                state is CameraSessionState.Capturing ||
                state is CameraSessionState.Recording)
    return CameraPreviewStatus(
        isPreviewActive = previewActive,
        activeCameraId = activeCameraId,
        lensFacing = activeLensFacing,
        hasAttachedSurface = surfaceProvider != null,
        hasBoundImageCapture = session?.hasBoundImageCapture == true,
        sessionState = state.stateName,
        hasBoundVideoCapture = session?.hasBoundVideoCapture == true,
        hasBoundImageAnalysis = session?.hasBoundImageAnalysis == true,
        activeCaptureFormat = (session?.boundOutputFormat ?: currentStillConfig.format).name,
        isFullResStillMode = currentStillConfig.requiresFullResStillBinding,
    )
  }

  /**
   * Binds CameraX Preview, ImageCapture, and VideoCapture to [lifecycleOwner] for the requested
   * [cameraId] or [lensFacing] (`BACK` / `FRONT`). Rapid consecutive calls coalesce to the latest
   * request so stale bindings are skipped cleanly.
   */
  suspend fun startPreview(
      lifecycleOwner: LifecycleOwner,
      cameraId: String? = null,
      lensFacing: String = "BACK",
      aspectRatio: String = currentAspectRatio,
      preferVideo: Boolean = false,
  ): CameraPreviewStatus {
    if (!hasCameraPermission()) {
      stateMachine.tryTransitionTo(
          CameraSessionState.Error(
              code = CameraErrorCode.PERMISSION_DENIED,
              message = "CAMERA permission must be granted before starting camera preview.",
              recoverable = false,
              cameraId = cameraId,
          ),
      )
      throw CameraPermissionException(
          "CAMERA permission must be granted before starting camera preview.",
      )
    }

    stopActiveRecordingIfAny()
    stopBurstCaptureIfAny()

    val normalizedFacing = if (lensFacing.equals("FRONT", ignoreCase = true)) "FRONT" else "BACK"
    val normalizedRatio = normalizeAspectRatio(aspectRatio)
    currentStillConfig = currentStillConfig.copy(aspectRatio = normalizedRatio)
    val baseConfig =
        DesiredPreviewConfig(
            lifecycleOwnerRef = WeakReference(lifecycleOwner),
            cameraId = cameraId?.trim()?.takeIf(String::isNotEmpty),
            lensFacing = normalizedFacing,
            aspectRatio = normalizedRatio,
            preferVideoOnFallback = preferVideo,
        )
    val config = applyStillPolicyToDesiredConfig(baseConfig, cameraIdOverride = baseConfig.cameraId)

    val requestId = latestRequestId.incrementAndGet()
    cancelRecoveryJob()
    recoveryAttemptCount = 0
    wasStoppedInBackground = false
    lastClosedInBackground = false
    desiredConfig = config

    val status =
        sessionMutex.withLock {
          if (requestId != latestRequestId.get()) {
            return@withLock getStatus()
          }
          bindDesiredConfigLocked(config = config, requestId = requestId, isRecovery = false)
        }
    applyActiveProControlsBestEffort()
    return status
  }

  /** Unbinds all CameraX use cases and resets session state to [CameraSessionState.Idle]. */
  suspend fun stopPreview(): CameraPreviewStatus {
    latestRequestId.incrementAndGet()
    cancelRecoveryJob()
    stopActiveRecordingIfAny()
    stopBurstCaptureIfAny()
    desiredConfig = null
    wasStoppedInBackground = false
    lastClosedInBackground = false
    recoveryAttemptCount = 0

    return sessionMutex.withLock {
      withContext(mainDispatcher) {
        detachCameraStateObserver()
        detachZoomStateObserver()
        detachTelemetryObserver()
        detachLifecycleObserver()
        activeSession?.clearImageAnalyzer()
        activeSession?.setSurfaceProvider(null)
        backend.unbindAll()
        activeSession = null
        activeRecording = null
        lastVideoRecordingStatus = null
        activeBurst = null
        lastBurstStatus = null
        videoEventThrottler.reset()
        proTelemetryThrottler.reset()
        burstEventThrottler.reset()
        histogramThrottler.reset()
        audioInputsThrottler.reset()
        audioInputMonitor.releaseRoute()
        if (eventListeners.isEmpty()) {
          stopAudioMonitor()
        }
        monitoringOverlayGeneration.incrementAndGet()
        monitoringHistogramGeneration.incrementAndGet()
        monitoringOverlaySink?.clear()
        currentMonitoringConfig = MonitoringConfig()
        guidedFrameSink = null
        guidedFrameBudget.reset()
        currentVideoConfig = VideoConfig()
        audioInputMonitor.setPreferredInputId(VideoConfig.DEFAULT_AUDIO_INPUT_ID)
        activeCameraId = null
        activeLensFacing = null
        currentZoomRatio = 1.0f
        currentExposureIndex = 0
        currentFlashMode = CameraFlashMode.OFF
        currentAspectRatio = ASPECT_RATIO_4_3
        currentStillConfig = StillCaptureConfig()
        currentProControls = ProControlState()
        latestLiveTelemetry = null
        lockedFocusDistanceFallback = null
        stateMachine.resetToIdle()
        Log.i(TAG, "Stopped CameraX preview")
        getStatus()
      }
    }
  }

  /** Sets zoom ratio clamped to the active camera's hardware zoom range. */
  suspend fun setZoomRatio(requestedZoom: Float): CameraZoomState {
    require(requestedZoom.isFinite()) { "Zoom ratio must be a finite number." }
    val session =
        activeSession
            ?: throw CameraSessionException(
                "Camera preview must be active before adjusting zoom.",
            )
    val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
    val range = resolveZoomRange(cameraId, session)
    val clampedZoom = requestedZoom.coerceIn(range.min, range.max)
    val requestId = latestZoomRequestId.incrementAndGet()

    try {
      session.setZoomRatio(clampedZoom)
    } catch (e: CameraOperationCancelledException) {
      if (requestId != latestZoomRequestId.get() || activeSession !== session) {
        return buildCurrentZoomState(cameraId, session, range)
      }
      throw CameraSessionException("Zoom ratio update cancelled", e)
    }

    val zoomState =
        buildZoomState(
            cameraId = cameraId,
            session = session,
            range = range,
            fallbackZoom = clampedZoom,
            fallbackLinear = null,
        )
    currentZoomRatio = zoomState.zoomRatio
    submitZoomChangedEvent(zoomState)
    onZoomOrLensStateChanged(session, cameraId, zoomState.zoomRatio)
    return zoomState
  }

  /** Sets normalized linear zoom (`0.0..1.0`) mapped across the hardware zoom range. */
  suspend fun setLinearZoom(requestedLinearZoom: Float): CameraZoomState {
    require(requestedLinearZoom.isFinite()) { "Linear zoom must be a finite number." }
    val session =
        activeSession
            ?: throw CameraSessionException(
                "Camera preview must be active before adjusting linear zoom.",
            )
    val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
    val range = resolveZoomRange(cameraId, session)
    val clampedLinear = requestedLinearZoom.coerceIn(0.0f, 1.0f)
    val requestId = latestZoomRequestId.incrementAndGet()

    try {
      session.setLinearZoom(clampedLinear)
    } catch (e: CameraOperationCancelledException) {
      if (requestId != latestZoomRequestId.get() || activeSession !== session) {
        return buildCurrentZoomState(cameraId, session, range)
      }
      throw CameraSessionException("Linear zoom update cancelled", e)
    }

    val fallbackZoom = computeZoomRatioFromLinear(clampedLinear, range)
    val zoomState =
        buildZoomState(
            cameraId = cameraId,
            session = session,
            range = range,
            fallbackZoom = fallbackZoom,
            fallbackLinear = clampedLinear,
        )
    currentZoomRatio = zoomState.zoomRatio
    submitZoomChangedEvent(zoomState)
    onZoomOrLensStateChanged(session, cameraId, zoomState.zoomRatio)
    return zoomState
  }

  /** Returns the active native monitoring tools configuration and attachment status. */
  fun getMonitoringConfig(): MonitoringStatus = buildMonitoringStatus()

  /**
   * Updates native monitoring tools (histogram, focus peaking, zebra warnings). Attaches or
   * detaches CameraX `ImageAnalysis` dynamically only when the overall enabled state changes.
   */
  suspend fun setMonitoringConfig(patch: MonitoringConfigPatch): MonitoringStatus =
      sessionMutex.withLock {
        val previous = currentMonitoringConfig
        val next = MonitoringConfigResolver.applyPatch(previous, patch)
        currentMonitoringConfig = next

        if (!next.histogramEnabled || !next.rgbHistogramEnabled) {
          monitoringHistogramGeneration.incrementAndGet()
          if (!next.histogramEnabled) {
            histogramThrottler.reset()
          }
        }
        if (!next.requiresOverlayOutput || !shouldRenderAnyOverlay(next)) {
          monitoringOverlayGeneration.incrementAndGet()
          monitoringOverlaySink?.clear()
        }

        val needsAnalysis = requiresImageAnalysis(next)
        val session = activeSession
        val existingDesired = desiredConfig
        if (existingDesired != null) {
          val updatedDesired = existingDesired.copy(enableImageAnalysis = needsAnalysis)
          desiredConfig = updatedDesired
          val bindingMismatch =
              session != null && (session.hasBoundImageAnalysis != needsAnalysis)
          val recordingOrBurstActive =
              activeRecording != null ||
                  stateMachine.current is CameraSessionState.Recording ||
                  activeBurst != null
          if (bindingMismatch && !recordingOrBurstActive) {
            rebindPreservingControlsLocked(updatedDesired)
          } else if (session != null && needsAnalysis && session.hasBoundImageAnalysis) {
            attachFrameAnalyzer(
                session = session,
                cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown",
                lensFacing = activeLensFacing ?: updatedDesired.lensFacing,
            )
          } else if (session != null && !needsAnalysis) {
            session.clearImageAnalyzer()
          }
        }

        buildMonitoringStatus()
      }

  /** Disables all native monitoring tools and detaches `ImageAnalysis` if bound. */
  suspend fun resetMonitoringConfig(): MonitoringStatus =
      setMonitoringConfig(
          MonitoringConfigPatch(
              histogramEnabled = false,
              rgbHistogramEnabled = false,
              focusPeakingEnabled = false,
              focusPeakingColor = FocusPeakingColor.RED,
              focusPeakingSensitivity = MonitoringConfig.DEFAULT_PEAKING_SENSITIVITY,
              zebraEnabled = false,
              zebraThreshold = MonitoringConfig.DEFAULT_ZEBRA_THRESHOLD,
          ),
      )

  /** Returns the guided frame stream lifecycle/attachment status and drop counters. */
  fun getGuidedFrameStreamStatus(): GuidedFrameStreamStatus = buildGuidedFrameStreamStatus()

  /**
   * Registers a native guided CV consumer. `ImageAnalysis` is bound (or the active session is
   * rebound) only while a sink is registered, and every incoming frame is subject to
   * [FrameStreamBudget] throttling/backpressure so stale frames are dropped instead of queued.
   *
   * Frames are delivered on the single CameraX analyzer executor with `STRATEGY_KEEP_ONLY_LATEST`.
   * Callers must invoke [stopGuidedFrameStream] when Guided Mode is left.
   */
  suspend fun startGuidedFrameStream(
      sink: CameraFrameSink,
      targetFps: Int = FrameStreamBudget.DEFAULT_TARGET_FPS,
  ): GuidedFrameStreamStatus =
      sessionMutex.withLock {
        guidedFrameSink = sink
        guidedFrameBudget = FrameStreamBudget(targetFps, clockMs)
        normalizeConfigForGuidedStreamLocked()
        reconcileImageAnalysisBindingLocked()
        buildGuidedFrameStreamStatus()
      }

  /** Detaches the guided CV consumer and drops `ImageAnalysis` when no monitoring tool needs it. */
  suspend fun stopGuidedFrameStream(): GuidedFrameStreamStatus =
      sessionMutex.withLock {
        guidedFrameSink = null
        guidedFrameBudget.reset()
        reconcileImageAnalysisBindingLocked()
        buildGuidedFrameStreamStatus()
      }

  /** Returns the capability-filtered active video configuration for the current camera. */
  fun getVideoConfig(): ResolvedVideoConfig {
    val cameraId = activeCameraId ?: activeSession?.resolvedCameraId ?: desiredConfig?.cameraId
    val profile = cameraId?.let(capabilityRegistry::getLensProfile)
    return VideoProfileResolver.resolve(cameraId, currentVideoConfig, profile)
  }

  /**
   * Updates advanced video configuration (resolution, FPS, stabilization, codec, bitrate tier,
   * 10-bit HDR, audio input) gated against the active camera's capabilities. Rebinds
   * `VideoCapture` when hardware recording pipeline properties change.
   */
  suspend fun setVideoConfig(patch: VideoConfigPatch): ResolvedVideoConfig {
    val preCameraId = activeCameraId ?: desiredConfig?.cameraId
    if (preCameraId != null && capabilityRegistry.getLensProfile(preCameraId) == null) {
      runCatching { ensureCapabilitiesCached() }
    }

    return sessionMutex.withLock {
      if (activeRecording != null || stateMachine.current is CameraSessionState.Recording) {
        throw CameraSessionException("Cannot update video configuration while recording is active.")
      }

      val nextRequested = VideoProfileResolver.applyPatch(currentVideoConfig, patch)
      val previousAudioId = currentVideoConfig.audioInputId
      currentVideoConfig = nextRequested
      if (nextRequested.audioInputId != previousAudioId) {
        audioInputMonitor.setPreferredInputId(nextRequested.audioInputId)
      }

      val cameraId = activeCameraId ?: activeSession?.resolvedCameraId ?: desiredConfig?.cameraId
      val profile = cameraId?.let(capabilityRegistry::getLensProfile)
      val previousResolved = desiredConfig?.videoConfig
      val nextResolved = VideoProfileResolver.resolve(cameraId, nextRequested, profile)

      val existingDesired = desiredConfig
      if (existingDesired != null) {
        val routePlan = audioInputMonitor.planRouteForRecording(nextResolved.audioInputId)
        val updatedDesired =
            applyStillPolicyToDesiredConfig(
                existingDesired.copy(
                    videoConfig = nextResolved,
                    videoAudioSource = routePlan.mediaRecorderAudioSource,
                ),
                cameraIdOverride = cameraId,
            )
        desiredConfig = updatedDesired
        val hwChanged =
            previousResolved == null || previousResolved.hardwareKey != nextResolved.hardwareKey
        val streamModeChanged = updatedDesired.streamBindingMode != existingDesired.streamBindingMode
        if (activeSession != null && (hwChanged || streamModeChanged)) {
          rebindPreservingControlsLocked(updatedDesired)
        }
      }

      nextResolved
    }
  }

  /** Resets advanced video configuration back to default `4K/30fps/EIS/H264/SDR/auto` settings. */
  suspend fun resetVideoConfig(): ResolvedVideoConfig =
      setVideoConfig(
          VideoConfigPatch(
              resolution = VideoResolutionPreset.UHD_4K,
              fps = VideoConfig.DEFAULT_FPS,
              stabilizationMode = VideoStabilizationMode.EIS,
              codec = VideoCodec.H264,
              bitrateTier = VideoBitrateTier.STANDARD,
              hdrMode = VideoHdrMode.SDR,
              audioInputId = VideoConfig.DEFAULT_AUDIO_INPUT_ID,
          ),
      )

  /** Returns connected microphone inputs (built-in, wired, USB-C, Bluetooth) and active route. */
  fun getAudioInputs(): AudioInputsSnapshot = audioInputMonitor.getSnapshot()

  /** Sets the preferred audio input ID (`auto`, `builtin`, or `device_<id>`). */
  fun setPreferredAudioInput(inputId: String): AudioInputsSnapshot {
    val trimmed = inputId.trim().takeIf(String::isNotEmpty) ?: VideoConfig.DEFAULT_AUDIO_INPUT_ID
    currentVideoConfig = currentVideoConfig.copy(audioInputId = trimmed)
    return audioInputMonitor.setPreferredInputId(trimmed)
  }

  /** Captures current active lens, still, Pro manual, and video configuration for preset saving. */
  fun capturePresetSnapshot(): Pair<ProPresetCameraSettings, ProPresetVideoSettings> {
    val cameraSettings =
        ProPresetCameraSettings(
            cameraId = activeCameraId ?: desiredConfig?.cameraId,
            lensFacing = activeLensFacing ?: desiredConfig?.lensFacing ?: "BACK",
            zoomRatio = currentZoomRatio,
            aspectRatio = currentAspectRatio,
            captureFormat = currentStillConfig.format.name,
            proPhotoMode = currentStillConfig.proPhotoMode,
            fullResolution = currentStillConfig.fullResolution,
            isoMode = currentProControls.isoMode.name,
            manualIso = currentProControls.manualIso,
            shutterMode = currentProControls.shutterMode.name,
            manualShutterSpeedNs = currentProControls.manualShutterSpeedNs,
            focusMode = currentProControls.focusMode.name,
            manualFocusDistanceDiopters = currentProControls.manualFocusDistanceDiopters,
            wbMode = currentProControls.wbMode.name,
            colorTemperatureKelvin = currentProControls.colorTemperatureKelvin,
            exposureCompensationIndex = currentExposureIndex,
        )
    val videoSettings =
        ProPresetVideoSettings(
            resolution = currentVideoConfig.resolution.wireName,
            fps = currentVideoConfig.fps,
            stabilizationMode = currentVideoConfig.stabilizationMode.name,
            codec = currentVideoConfig.codec.name,
            bitrateTier = currentVideoConfig.bitrateTier.name,
            hdrMode = currentVideoConfig.hdrMode.name,
            audioInputId = currentVideoConfig.audioInputId,
        )
    return cameraSettings to videoSettings
  }

  /** Applies a saved shooting preset (lens, still format, Pro manual controls, and video profile). */
  suspend fun applyShootingPreset(
      lifecycleOwner: LifecycleOwner?,
      cameraSettings: ProPresetCameraSettings,
      videoSettings: ProPresetVideoSettings,
  ) {
    if (activeRecording != null || stateMachine.current is CameraSessionState.Recording) {
      throw CameraSessionException("Cannot apply shooting preset while video recording is active.")
    }
    if (activeBurst != null) {
      throw CameraSessionException("Cannot apply shooting preset while burst capture is active.")
    }

    val targetCameraId = cameraSettings.cameraId?.trim()?.takeIf(String::isNotEmpty)
    if (lifecycleOwner != null) {
      val needsLensSwitch =
          activeSession == null ||
              (targetCameraId != null && targetCameraId != activeCameraId) ||
              (!cameraSettings.lensFacing.equals(activeLensFacing ?: "", ignoreCase = true))
      if (needsLensSwitch) {
        if (targetCameraId != null) {
          selectManualLens(
              lifecycleOwner = lifecycleOwner,
              options =
                  ManualLensOptions(
                      cameraId = targetCameraId,
                      zoomRatio = cameraSettings.zoomRatio,
                  ),
          )
        } else {
          startPreview(
              lifecycleOwner = lifecycleOwner,
              cameraId = null,
              lensFacing = cameraSettings.lensFacing,
              aspectRatio = cameraSettings.aspectRatio,
          )
          cameraSettings.zoomRatio?.let { setZoomRatio(it) }
        }
      } else if (cameraSettings.zoomRatio != null) {
        setZoomRatio(cameraSettings.zoomRatio)
      }
    }

    setStillCaptureConfig(
        StillCaptureConfigPatch(
            format = runCatching { StillCaptureFormat.fromString(cameraSettings.captureFormat) }.getOrNull(),
            proPhotoMode = cameraSettings.proPhotoMode,
            fullResolution = cameraSettings.fullResolution,
            aspectRatio = cameraSettings.aspectRatio,
        ),
    )

    setVideoConfig(
        VideoConfigPatch(
            resolution = runCatching { VideoResolutionPreset.fromString(videoSettings.resolution) }.getOrNull(),
            fps = videoSettings.fps.takeIf { it in VideoConfig.SUPPORTED_FPS_OPTIONS },
            stabilizationMode =
                runCatching { VideoStabilizationMode.fromString(videoSettings.stabilizationMode) }.getOrNull(),
            codec = runCatching { VideoCodec.fromString(videoSettings.codec) }.getOrNull(),
            bitrateTier = runCatching { VideoBitrateTier.fromString(videoSettings.bitrateTier) }.getOrNull(),
            hdrMode = runCatching { VideoHdrMode.fromString(videoSettings.hdrMode) }.getOrNull(),
            audioInputId = videoSettings.audioInputId,
        ),
    )

    if (activeSession != null) {
      setProControls(
          ProControlsPatch(
              isoMode = runCatching { ProControlMode.fromString(cameraSettings.isoMode) }.getOrNull(),
              manualIso = cameraSettings.manualIso,
              shutterMode = runCatching { ProControlMode.fromString(cameraSettings.shutterMode) }.getOrNull(),
              manualShutterSpeedNs = cameraSettings.manualShutterSpeedNs,
              focusMode = runCatching { ProControlMode.fromString(cameraSettings.focusMode) }.getOrNull(),
              manualFocusDistanceDiopters = cameraSettings.manualFocusDistanceDiopters,
              wbMode = runCatching { CameraWhiteBalanceMode.fromString(cameraSettings.wbMode) }.getOrNull(),
              colorTemperatureKelvin = cameraSettings.colorTemperatureKelvin,
          ),
      )
      setExposureCompensationIndex(cameraSettings.exposureCompensationIndex)
    }
  }

  /** Returns the active Pro manual control state for the current camera and zoom. */
  fun getProControlState(): ProControlState {
    val cameraId = activeCameraId ?: activeSession?.resolvedCameraId
    if (cameraId == null) {
      return currentProControls
    }
    return ProControlResolver.resolve(
        current = currentProControls,
        patch = ProControlsPatch(),
        profile = capabilityRegistry.getLensProfile(cameraId),
        isFixedFocusAtActiveZoom = capabilityRegistry.isFixedFocusAtZoom(cameraId, currentZoomRatio),
        liveTelemetry = latestLiveTelemetry,
        activePhysicalCameraId = resolveActivePhysicalCameraId(cameraId, currentZoomRatio),
    )
  }

  /**
   * Updates Pro manual controls (ISO, shutter speed, manual focus, white balance, AF-L, AE-L),
   * clamping parameters to hardware bounds, guarding fixed-focus / unsupported controls, and
   * applying Camera2 [CaptureRequestOptions] via [Camera2CameraControl].
   */
  suspend fun setProControls(patch: ProControlsPatch): ProControlState {
    val session =
        activeSession
            ?: throw CameraSessionException(
                "Camera preview must be active before updating Pro controls.",
            )
    val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
    val profile = capabilityRegistry.getLensProfile(cameraId)
    val isFixed = capabilityRegistry.isFixedFocusAtZoom(cameraId, currentZoomRatio)
    val physicalId = resolveActivePhysicalCameraId(cameraId, currentZoomRatio)

    val previous = currentProControls
    val next =
        ProControlResolver.resolve(
            current = previous,
            patch = patch,
            profile = profile,
            isFixedFocusAtActiveZoom = isFixed,
            liveTelemetry = latestLiveTelemetry,
            activePhysicalCameraId = physicalId,
        )

    if (next.focusMode == ProControlMode.AUTO && next.afLocked) {
      if (!previous.afLocked || previous.focusMode == ProControlMode.MANUAL ||
          lockedFocusDistanceFallback == null) {
        lockedFocusDistanceFallback =
            latestLiveTelemetry?.focusDistanceDiopters ?: profile?.hyperfocalDistanceDiopters ?: 0.0f
      }
    } else {
      lockedFocusDistanceFallback = null
    }

    currentProControls = next
    val request =
        ProControlResolver.toCamera2Request(
            state = next,
            profile = profile,
            liveTelemetry = latestLiveTelemetry,
            lockedFocusDistanceFallback = lockedFocusDistanceFallback,
        )
    val requestId = latestProRequestId.incrementAndGet()
    try {
      session.applyCamera2CaptureRequestOptions(request)
    } catch (e: CameraOperationCancelledException) {
      if (requestId != latestProRequestId.get() || activeSession !== session) {
        return currentProControls
      }
      throw CameraSessionException("Pro control update cancelled", e)
    }

    submitProTelemetryEvent(cameraId = cameraId, forceImmediate = true)
    return next
  }

  /** Resets all manual Pro controls and AF-L/AE-L locks back to AUTO defaults. */
  suspend fun resetProControls(): ProControlState {
    val session = activeSession
    val cameraId = activeCameraId ?: session?.resolvedCameraId
    val profile = cameraId?.let(capabilityRegistry::getLensProfile)
    val isFixed =
        cameraId?.let { capabilityRegistry.isFixedFocusAtZoom(it, currentZoomRatio) } ?: false
    val physicalId = cameraId?.let { resolveActivePhysicalCameraId(it, currentZoomRatio) }

    latestProRequestId.incrementAndGet()
    lockedFocusDistanceFallback = null
    val resetState =
        ProControlResolver.resolve(
            current = ProControlState(cameraId = cameraId),
            patch = ProControlsPatch(),
            profile = profile,
            isFixedFocusAtActiveZoom = isFixed,
            liveTelemetry = latestLiveTelemetry,
            activePhysicalCameraId = physicalId,
        )
    currentProControls = resetState

    if (session != null) {
      try {
        session.clearCamera2CaptureRequestOptions()
      } catch (_: CameraOperationCancelledException) {
        // Superseded by session change
      }
      if (cameraId != null) {
        submitProTelemetryEvent(cameraId = cameraId, forceImmediate = true)
      }
    }
    return resetState
  }

  /**
   * Selects a specific camera lens (`0` Logical, `2` Ultrawide, `1` Front, `3` Front Secondary)
   * with optional [ManualLensOptions.zoomRatio] (`1×` / `3×` on logical `0`). If a physical-only
   * sub-camera ID (such as `5` or `6`) is supplied, routes through its parent logical camera at
   * the matching optical zoom ratio when capabilities are cached.
   */
  suspend fun selectManualLens(
      lifecycleOwner: LifecycleOwner,
      options: ManualLensOptions,
  ): CameraPreviewStatus {
    val requestedId = options.cameraId.trim()
    require(requestedId.isNotEmpty()) { "Manual lens cameraId must not be empty." }

    val requestedProfile = capabilityRegistry.getLensProfile(requestedId)
    val targetCameraId: String
    val targetZoom: Float?
    val targetFacing: String

    if (requestedProfile != null && requestedProfile.isPhysicalOnly) {
      val rawDevice =
          capabilityRegistry.getCachedSnapshot()?.cameras?.firstOrNull { it.cameraId == requestedId }
      val parentId = rawDevice?.parentLogicalIds?.firstOrNull()
          ?: throw IllegalArgumentException(
              "Physical-only lens '$requestedId' has no parent logical camera.",
          )
      val parentProfile = capabilityRegistry.getLensProfile(parentId)
      targetCameraId = parentId
      targetFacing = parentProfile?.lensFacing ?: requestedProfile.lensFacing
      targetZoom =
          options.zoomRatio ?: inferZoomRatioForPhysicalSubCamera(parentProfile, requestedProfile)
    } else {
      targetCameraId = requestedId
      targetFacing = requestedProfile?.lensFacing ?: (activeLensFacing ?: "BACK")
      targetZoom = options.zoomRatio
    }

    startPreview(
        lifecycleOwner = lifecycleOwner,
        cameraId = targetCameraId,
        lensFacing = targetFacing,
        aspectRatio = currentAspectRatio,
    )
    if (targetZoom != null) {
      setZoomRatio(targetZoom)
    }
    return getStatus()
  }

  /**
   * Triggers tap-to-focus and metering at normalized preview coordinates `(0..1, 0..1)`.
   * Fixed-focus lenses (such as S25 ultrawide `cameraId=2` or logical `0` below `1.0x`) skip AF
   * gracefully, perform AE metering when supported, and report [CameraFocusState.FIXED_FOCUS].
   */
  suspend fun focusAtPoint(normalizedX: Float, normalizedY: Float): CameraFocusStateResult {
    require(normalizedX.isFinite() && normalizedY.isFinite()) {
      "Focus coordinates must be finite numbers."
    }
    val session =
        activeSession
            ?: throw CameraSessionException(
                "Camera preview must be active before focusing.",
            )
    val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
    val x = normalizedX.coerceIn(0.0f, 1.0f)
    val y = normalizedY.coerceIn(0.0f, 1.0f)
    val requestId = latestFocusRequestId.incrementAndGet()

    val meteringPoint =
        withContext(mainDispatcher) {
          meteringPointSource?.createMeteringPoint(x, y)
              ?: defaultMeteringPointSource.createMeteringPoint(x, y)
        } ?: throw CameraSessionException("Preview metering surface is not ready.")

    val isFixedFocus = capabilityRegistry.isFixedFocusAtZoom(cameraId, currentZoomRatio)
    val manualOrLockedFocus =
        !isFixedFocus &&
            (currentProControls.focusMode == ProControlMode.MANUAL || currentProControls.afLocked)
    if (isFixedFocus || manualOrLockedFocus) {
      val aeAllowed =
          currentProControls.isoMode == ProControlMode.AUTO &&
              currentProControls.shutterMode == ProControlMode.AUTO &&
              !currentProControls.aeLocked
      val aeSupported =
          aeAllowed && session.isFocusMeteringSupported(meteringPoint, FocusMeteringAction.FLAG_AE)
      var aeMetered = false
      if (aeSupported) {
        try {
          session.startFocusAndMetering(
              point = meteringPoint,
              flags = FocusMeteringAction.FLAG_AE,
              autoCancelSeconds = DEFAULT_FOCUS_AUTO_CANCEL_SECONDS,
          )
          aeMetered = true
        } catch (_: CameraOperationCancelledException) {
          // Superseded by a newer tap or session change
        }
      }
      val result =
          CameraFocusStateResult(
              cameraId = cameraId,
              state = if (isFixedFocus) CameraFocusState.FIXED_FOCUS else CameraFocusState.LOCKED,
              normalizedX = x,
              normalizedY = y,
              isFixedFocus = isFixedFocus,
              isFocusSuccessful = if (isFixedFocus) false else true,
              aeMetered = aeMetered,
          )
      if (requestId == latestFocusRequestId.get() && activeSession === session) {
        submitFocusStateEvent(result)
      }
      return result
    }

    val afFlags =
        FocusMeteringAction.FLAG_AF or
            FocusMeteringAction.FLAG_AE or
            FocusMeteringAction.FLAG_AWB
    if (!session.isFocusMeteringSupported(meteringPoint, afFlags)) {
      val unsupported =
          CameraFocusStateResult(
              cameraId = cameraId,
              state = CameraFocusState.UNSUPPORTED,
              normalizedX = x,
              normalizedY = y,
              isFixedFocus = false,
              isFocusSuccessful = false,
              aeMetered = false,
          )
      submitFocusStateEvent(unsupported)
      return unsupported
    }

    submitFocusStateEvent(
        CameraFocusStateResult(
            cameraId = cameraId,
            state = CameraFocusState.FOCUSING,
            normalizedX = x,
            normalizedY = y,
            isFixedFocus = false,
            isFocusSuccessful = null,
            aeMetered = false,
        ),
    )

    val isFocusSuccessful =
        try {
          session.startFocusAndMetering(
              point = meteringPoint,
              flags = afFlags,
              autoCancelSeconds = DEFAULT_FOCUS_AUTO_CANCEL_SECONDS,
          )
        } catch (e: CameraOperationCancelledException) {
          if (requestId != latestFocusRequestId.get() || activeSession !== session) {
            return CameraFocusStateResult(
                cameraId = cameraId,
                state = CameraFocusState.IDLE,
                normalizedX = x,
                normalizedY = y,
                isFixedFocus = false,
                isFocusSuccessful = null,
                aeMetered = false,
            )
          }
          throw CameraSessionException("Focus and metering cancelled", e)
        }

    val finalState =
        if (isFocusSuccessful) CameraFocusState.LOCKED else CameraFocusState.FAILED
    val result =
        CameraFocusStateResult(
            cameraId = cameraId,
            state = finalState,
            normalizedX = x,
            normalizedY = y,
            isFixedFocus = false,
            isFocusSuccessful = isFocusSuccessful,
            aeMetered = true,
        )
    if (requestId == latestFocusRequestId.get() && activeSession === session) {
      submitFocusStateEvent(result)
    }
    return result
  }

  /** Cancels active tap-to-focus/metering lock and returns to continuous AF/AE. */
  suspend fun cancelFocusAndMetering(): CameraFocusStateResult {
    val session =
        activeSession
            ?: throw CameraSessionException(
                "Camera preview must be active before cancelling focus.",
            )
    val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
    latestFocusRequestId.incrementAndGet()
    try {
      session.cancelFocusAndMetering()
    } catch (_: CameraOperationCancelledException) {
      // Safe no-op if already superseded
    }

    val isFixedFocus = capabilityRegistry.isFixedFocusAtZoom(cameraId, currentZoomRatio)
    val state = if (isFixedFocus) CameraFocusState.FIXED_FOCUS else CameraFocusState.IDLE
    val result =
        CameraFocusStateResult(
            cameraId = cameraId,
            state = state,
            normalizedX = null,
            normalizedY = null,
            isFixedFocus = isFixedFocus,
            isFocusSuccessful = null,
            aeMetered = false,
        )
    submitFocusStateEvent(result)
    return result
  }

  /** Sets exposure compensation index clamped to hardware `CONTROL_AE_COMPENSATION_RANGE`. */
  suspend fun setExposureCompensationIndex(requestedIndex: Int): CameraExposureState {
    val session =
        activeSession
            ?: throw CameraSessionException(
                "Camera preview must be active before adjusting exposure compensation.",
            )
    val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
    val liveCapability = session.getExposureCapability()
    val profile = capabilityRegistry.getLensProfile(cameraId)

    val isSupported: Boolean
    val range: IntRangeInfo
    val stepEv: Double
    if (liveCapability != null) {
      isSupported =
          liveCapability.isSupported &&
              liveCapability.range.min < liveCapability.range.max &&
              liveCapability.stepEv > 0.0
      range = liveCapability.range
      stepEv = liveCapability.stepEv
    } else if (profile != null) {
      isSupported = profile.supportsExposureCompensation
      range = profile.exposureCompensationRange
      stepEv = profile.exposureCompensationStep
    } else {
      isSupported = false
      range = IntRangeInfo(0, 0)
      stepEv = 0.0
    }

    if (!isSupported) {
      return CameraExposureState(
          cameraId = cameraId,
          exposureCompensationIndex = 0,
          minIndex = 0,
          maxIndex = 0,
          stepEv = 0.0,
          exposureCompensationEv = 0.0,
          isSupported = false,
      )
    }

    val clampedIndex = requestedIndex.coerceIn(range.min, range.max)
    val appliedIndex =
        try {
          session.setExposureCompensationIndex(clampedIndex)
        } catch (_: CameraOperationCancelledException) {
          clampedIndex
        }
    currentExposureIndex = appliedIndex
    return CameraExposureState(
        cameraId = cameraId,
        exposureCompensationIndex = appliedIndex,
        minIndex = range.min,
        maxIndex = range.max,
        stepEv = stepEv,
        exposureCompensationEv = appliedIndex * stepEv,
        isSupported = true,
    )
  }

  /** Sets capture flash or continuous torch mode (`OFF`, `AUTO`, `ON`, `TORCH`). */
  suspend fun setFlashMode(mode: CameraFlashMode): CameraFlashState {
    val session =
        activeSession
            ?: throw CameraSessionException(
                "Camera preview must be active before updating flash mode.",
            )
    val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
    return applyFlashMode(session, cameraId, mode)
  }

  /**
   * Updates the active photo capture aspect ratio (`4:3`, `16:9`, `1:1`, `full`). Rebinds
   * CameraX use cases only when the underlying hardware stream ratio (`4:3` vs `16:9`) changes.
   */
  suspend fun setAspectRatio(aspectRatio: String): CameraPreviewStatus {
    val normalizedRatio = normalizeAspectRatio(aspectRatio)
    return sessionMutex.withLock {
      if (activeRecording != null || stateMachine.current is CameraSessionState.Recording) {
        throw CameraSessionException("Cannot change aspect ratio while video recording is active.")
      }
      if (activeBurst != null) {
        throw CameraSessionException("Cannot change aspect ratio while burst capture is active.")
      }
      val previousRatio = currentAspectRatio
      val bucketChanged = useCaseAspectRatioBucket(previousRatio) != useCaseAspectRatioBucket(normalizedRatio)
      currentAspectRatio = normalizedRatio
      currentStillConfig =
          currentStillConfig.copy(
              aspectRatio = normalizedRatio,
              targetResolution = if (bucketChanged) null else currentStillConfig.targetResolution,
          )
      val existingConfig = desiredConfig
      if (existingConfig == null) {
        return@withLock getStatus()
      }

      val updatedConfig =
          applyStillPolicyToDesiredConfig(
              existingConfig.copy(aspectRatio = normalizedRatio),
              cameraIdOverride = activeCameraId ?: existingConfig.cameraId,
          )
      desiredConfig = updatedConfig

      val needsHardwareRebind =
          activeSession == null ||
              bucketChanged ||
              updatedConfig.targetStillSize != existingConfig.targetStillSize
      if (!needsHardwareRebind) {
        return@withLock getStatus()
      }

      rebindPreservingControlsLocked(updatedConfig)
    }
  }

  /** Returns the active still capture configuration (format, full-res mode, resolution, aspect ratio). */
  fun getStillCaptureConfig(): StillCaptureConfig = currentStillConfig

  /** Returns selectable capture resolutions for [aspectRatio] on [cameraId] (or active camera). */
  fun getSupportedStillResolutions(
      cameraId: String? = activeCameraId,
      aspectRatio: String = currentAspectRatio,
  ): List<StillResolutionOption> {
    val resolvedId = cameraId ?: activeCameraId ?: return emptyList()
    val rawDevice =
        capabilityRegistry.getCachedSnapshot()?.cameras?.firstOrNull { it.cameraId == resolvedId }
    return StillResolutionSelector.getSupportedResolutions(rawDevice, normalizeAspectRatio(aspectRatio))
  }

  /**
   * Updates still capture format (`JPEG`, `RAW`, `JPEG_RAW`, `HEIF`), Pro Photo / full-res stream
   * policy (unbinding `VideoCapture` when needed), aspect ratio, and target resolution.
   */
  suspend fun setStillCaptureConfig(patch: StillCaptureConfigPatch): StillCaptureConfig {
    val targetFormat = patch.format ?: currentStillConfig.format
    val cameraIdForCheck = activeCameraId ?: desiredConfig?.cameraId
    if (targetFormat != StillCaptureFormat.JPEG &&
        cameraIdForCheck != null &&
        capabilityRegistry.getLensProfile(cameraIdForCheck) == null) {
      runCatching { ensureCapabilitiesCached() }
    }

    return sessionMutex.withLock {
      if (activeRecording != null || stateMachine.current is CameraSessionState.Recording) {
        throw CameraSessionException("Cannot change capture configuration while video recording is active.")
      }
      if (activeBurst != null) {
        throw CameraSessionException("Cannot change capture configuration while burst capture is active.")
      }

      val cameraId = activeCameraId ?: desiredConfig?.cameraId
      val normalizedRatio = normalizeAspectRatio(patch.aspectRatio ?: currentStillConfig.aspectRatio)
      val bucketChanged =
          useCaseAspectRatioBucket(currentStillConfig.aspectRatio) !=
              useCaseAspectRatioBucket(normalizedRatio)
      val resolvedTarget =
          when {
            patch.clearTargetResolution -> null
            patch.targetResolution != null -> {
              require(patch.targetResolution.width > 0 && patch.targetResolution.height > 0) {
                "targetResolution dimensions must be positive."
              }
              val rawDevice =
                  cameraId?.let { id ->
                    capabilityRegistry.getCachedSnapshot()?.cameras?.firstOrNull { it.cameraId == id }
                  }
              val resolvedOption =
                  StillResolutionSelector.resolveHardwareCaptureSize(
                      rawDevice,
                      normalizedRatio,
                      patch.targetResolution,
                  )
              if (resolvedOption != null) {
                SizeInfo(resolvedOption.width, resolvedOption.height, resolvedOption.megapixels)
              } else {
                patch.targetResolution
              }
            }
            bucketChanged -> null
            else -> currentStillConfig.targetResolution
          }

      validateStillFormatCapabilityLocked(cameraId, targetFormat, activeSession)

      val nextConfig =
          StillCaptureConfig(
              format = targetFormat,
              proPhotoMode = patch.proPhotoMode ?: currentStillConfig.proPhotoMode,
              fullResolution = patch.fullResolution ?: currentStillConfig.fullResolution,
              targetResolution = resolvedTarget,
              aspectRatio = normalizedRatio,
          )
      val previousConfig = currentStillConfig
      currentStillConfig = nextConfig
      currentAspectRatio = normalizedRatio

      val existingDesired = desiredConfig
      if (existingDesired == null) {
        return@withLock nextConfig
      }

      val updatedDesired =
          applyStillPolicyToDesiredConfig(
              existingDesired.copy(
                  aspectRatio = normalizedRatio,
                  preferVideoOnFallback = false,
              ),
              cameraIdOverride = cameraId,
          )
      desiredConfig = updatedDesired

      val needsHardwareRebind =
          activeSession == null ||
              updatedDesired.streamBindingMode != existingDesired.streamBindingMode ||
              backendEffectiveFormat(updatedDesired.stillOutputFormat) !=
                  backendEffectiveFormat(existingDesired.stillOutputFormat) ||
              updatedDesired.targetStillSize != existingDesired.targetStillSize ||
              useCaseAspectRatioBucket(previousConfig.aspectRatio) !=
                  useCaseAspectRatioBucket(nextConfig.aspectRatio)
      if (needsHardwareRebind) {
        rebindPreservingControlsLocked(updatedDesired)
      } else {
        submitCameraStateEvent(stateMachine.current)
      }
      nextConfig
    }
  }

  /**
   * Captures a still photo (`JPEG`, `RAW`, `JPEG+RAW`, or `HEIF`) with rotation, aspect ratio,
   * flash mode, shutter feedback callback, EXIF/DNG metadata preservation, and MediaStore
   * persistence under `Pictures/Shutterly`. Automatically ensures `VideoCapture` is unbound when
   * Pro Photo / RAW / Full-Res capture is active.
   */
  suspend fun capturePhoto(
      options: CapturePhotoOptions = CapturePhotoOptions(),
      onShutter: (() -> Unit)? = null,
  ): PhotoCaptureResult {
    val requestedFormat = options.format ?: currentStillConfig.format
    val preCheckCameraId = activeCameraId ?: desiredConfig?.cameraId
    if (requestedFormat != StillCaptureFormat.JPEG &&
        preCheckCameraId != null &&
        capabilityRegistry.getLensProfile(preCheckCameraId) == null) {
      runCatching { ensureCapabilitiesCached() }
    }

    return sessionMutex.withLock {
      if (!hasCameraPermission()) {
        throw CameraPermissionException(
            "CAMERA permission must be granted before capturing a photo.",
        )
      }
      if (activeRecording != null || stateMachine.current is CameraSessionState.Recording) {
        throw CameraSessionException("Cannot capture photo while video recording is active.")
      }
      if (activeBurst != null) {
        throw CameraSessionException("Cannot capture single photo while burst capture is active.")
      }
      var session =
          activeSession
              ?: throw CameraSessionException(
                  "Camera preview must be active before capturing a photo.",
              )

      val cameraIdForCap = activeCameraId ?: session.resolvedCameraId ?: "unknown"
      validateStillFormatCapabilityLocked(cameraIdForCap, requestedFormat, session = null)

      val effectiveAspectRatio = normalizeAspectRatio(options.aspectRatio ?: currentAspectRatio)
      val effectiveTargetRes = options.targetResolution ?: currentStillConfig.targetResolution
      val needsFullRes =
          currentStillConfig.requiresFullResStillBinding ||
              requestedFormat != StillCaptureFormat.JPEG ||
              effectiveTargetRes != null
      val requiredBindingMode =
          if (needsFullRes) StreamBindingMode.STILL_FULL_RES else StreamBindingMode.PHOTO_AND_VIDEO
      val requiredBackendFormat = backendEffectiveFormat(requestedFormat)
      val resolvedHardwareSize =
          resolveHardwareTargetSize(cameraIdForCap, effectiveAspectRatio, effectiveTargetRes)

      val currentDesired = desiredConfig
      val needsRebind =
          !session.hasBoundImageCapture ||
              (needsFullRes && session.hasBoundVideoCapture) ||
              backendEffectiveFormat(session.boundOutputFormat) != requiredBackendFormat ||
              (currentDesired != null && currentDesired.targetStillSize != resolvedHardwareSize)

      if (needsRebind) {
        val config =
            currentDesired
                ?: throw CameraSessionException("Camera configuration is unavailable for rebind.")
        val captureConfig =
            config.copy(
                aspectRatio = effectiveAspectRatio,
                preferVideoOnFallback = false,
                streamBindingMode = requiredBindingMode,
                stillOutputFormat = requestedFormat,
                targetStillSize = resolvedHardwareSize,
            )
        desiredConfig = captureConfig
        rebindPreservingControlsLocked(captureConfig)
        session =
            activeSession?.takeIf { it.hasBoundImageCapture }
                ?: throw CameraSessionException(
                    "ImageCapture is not supported on the active camera.",
                )
      }

      validateStillFormatCapabilityLocked(cameraIdForCap, requestedFormat, session = session)

      val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
      val lensFacing = activeLensFacing ?: "BACK"
      val surfaceRotation =
          if (options.rotationDegrees != null) {
            degreesToSurfaceRotation(options.rotationDegrees)
          } else {
            displayRotationProvider()
          }
      val rotationDegrees =
          if (options.rotationDegrees != null) {
            normalizeQuarterTurnDegrees(options.rotationDegrees)
          } else {
            surfaceRotationToDegrees(surfaceRotation)
          }
      session.setTargetRotation(surfaceRotation)

      val effectiveFlash =
          if (options.flashMode != null && options.flashMode != currentFlashMode) {
            applyFlashMode(session, cameraId, options.flashMode).activeMode
          } else if (options.flashMode != null) {
            if (hasFlashUnit(session, cameraId)) options.flashMode else CameraFlashMode.OFF
          } else {
            currentFlashMode
          }

      if (stateMachine.current is CameraSessionState.Previewing) {
        stateMachine.tryTransitionTo(CameraSessionState.Capturing(cameraId, lensFacing))
      }

      val groupId = nextCaptureGroupId(wallClockMs())
      try {
        val captured =
            executeStillCaptureToStagingAndPersist(
                session = session,
                cameraId = cameraId,
                lensFacing = lensFacing,
                format = requestedFormat,
                aspectRatio = effectiveAspectRatio,
                rotationDegrees = rotationDegrees,
                flashMode = effectiveFlash,
                captureGroupId = groupId,
                generateThumbnail = true,
                onShutter = {
                  onShutter?.invoke()
                  val shutterEvent =
                      ShutterEvent(
                          cameraId = cameraId,
                          lensFacing = lensFacing,
                          aspectRatio = effectiveAspectRatio,
                          flashMode = effectiveFlash.name,
                          timestampMs = clockMs(),
                      )
                  eventListeners.forEach { listener -> listener.onShutter(shutterEvent) }
                },
            )

        if (stateMachine.current is CameraSessionState.Capturing && activeSession === session) {
          stateMachine.tryTransitionTo(CameraSessionState.Previewing(cameraId, lensFacing))
        }

        Log.i(
            TAG,
            "Photo saved to MediaStore: format=${captured.captureFormat} uri=${captured.mediaUri} " +
                "rawUri=${captured.rawMediaUri} ${captured.width}x${captured.height} " +
                "ratio=$effectiveAspectRatio flash=$effectiveFlash durationMs=${captured.captureDurationMs}",
        )
        captured
      } catch (t: Throwable) {
        if (stateMachine.current is CameraSessionState.Capturing) {
          if (activeSession === session) {
            stateMachine.tryTransitionTo(CameraSessionState.Previewing(cameraId, lensFacing))
          } else {
            stateMachine.tryTransitionTo(
                CameraSessionState.Error(
                    code = CameraErrorCode.RECOVERABLE_ERROR,
                    message = t.message ?: "Capture aborted by session change",
                    recoverable = true,
                    cameraId = cameraId,
                ),
            )
          }
        }
        throw t
      }
    }
  }

  /** Returns the current or most recent bounded burst capture status. */
  fun getBurstCaptureStatus(): BurstCaptureStatus {
    val tracker = activeBurst
    if (tracker != null) {
      return buildBurstStatus(tracker)
    }
    return lastBurstStatus ?: BurstCaptureStatus()
  }

  /**
   * Starts a bounded burst capture sequence with an explicit in-flight frame budget and
   * non-blocking `MediaStore` persistence. Call [stopBurstCapture] to halt early and await all
   * pending saves.
   */
  suspend fun startBurstCapture(
      options: BurstCaptureOptions = BurstCaptureOptions(),
  ): BurstCaptureStatus {
    val requestedFormat = options.format ?: currentStillConfig.format
    val preCheckCameraId = activeCameraId ?: desiredConfig?.cameraId
    if (requestedFormat != StillCaptureFormat.JPEG &&
        preCheckCameraId != null &&
        capabilityRegistry.getLensProfile(preCheckCameraId) == null) {
      runCatching { ensureCapabilitiesCached() }
    }

    return sessionMutex.withLock {
      if (!hasCameraPermission()) {
        throw CameraPermissionException(
            "CAMERA permission must be granted before starting burst capture.",
        )
      }
      if (activeRecording != null || stateMachine.current is CameraSessionState.Recording) {
        throw CameraSessionException("Cannot start burst capture while video recording is active.")
      }
      if (activeBurst != null || stateMachine.current is CameraSessionState.Capturing) {
        throw CameraSessionException("A photo or burst capture is already in progress.")
      }
      var session =
          activeSession
              ?: throw CameraSessionException(
                  "Camera preview must be active before starting burst capture.",
              )

      val cameraIdForCap = activeCameraId ?: session.resolvedCameraId ?: "unknown"
      validateStillFormatCapabilityLocked(cameraIdForCap, requestedFormat, session = null)

      val effectiveAspectRatio = normalizeAspectRatio(options.aspectRatio ?: currentAspectRatio)
      val effectiveTargetRes = options.targetResolution ?: currentStillConfig.targetResolution
      val needsFullRes =
          currentStillConfig.requiresFullResStillBinding ||
              requestedFormat != StillCaptureFormat.JPEG ||
              effectiveTargetRes != null
      val requiredBindingMode =
          if (needsFullRes) StreamBindingMode.STILL_FULL_RES else StreamBindingMode.PHOTO_AND_VIDEO
      val requiredBackendFormat = backendEffectiveFormat(requestedFormat)
      val resolvedHardwareSize =
          resolveHardwareTargetSize(cameraIdForCap, effectiveAspectRatio, effectiveTargetRes)

      val currentDesired = desiredConfig
      val needsRebind =
          !session.hasBoundImageCapture ||
              (needsFullRes && session.hasBoundVideoCapture) ||
              backendEffectiveFormat(session.boundOutputFormat) != requiredBackendFormat ||
              (currentDesired != null && currentDesired.targetStillSize != resolvedHardwareSize)

      if (needsRebind) {
        val config =
            currentDesired
                ?: throw CameraSessionException("Camera configuration is unavailable for rebind.")
        val burstDesired =
            config.copy(
                aspectRatio = effectiveAspectRatio,
                preferVideoOnFallback = false,
                streamBindingMode = requiredBindingMode,
                stillOutputFormat = requestedFormat,
                targetStillSize = resolvedHardwareSize,
            )
        desiredConfig = burstDesired
        rebindPreservingControlsLocked(burstDesired)
        session =
            activeSession?.takeIf { it.hasBoundImageCapture }
                ?: throw CameraSessionException(
                    "ImageCapture is not supported on the active camera.",
                )
      }

      validateStillFormatCapabilityLocked(cameraIdForCap, requestedFormat, session = session)

      val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
      val lensFacing = activeLensFacing ?: "BACK"
      val surfaceRotation =
          if (options.rotationDegrees != null) {
            degreesToSurfaceRotation(options.rotationDegrees)
          } else {
            displayRotationProvider()
          }
      val rotationDegrees =
          if (options.rotationDegrees != null) {
            normalizeQuarterTurnDegrees(options.rotationDegrees)
          } else {
            surfaceRotationToDegrees(surfaceRotation)
          }
      session.setTargetRotation(surfaceRotation)

      val effectiveFlash =
          if (options.flashMode != null && options.flashMode != currentFlashMode) {
            applyFlashMode(session, cameraId, options.flashMode).activeMode
          } else if (options.flashMode != null) {
            if (hasFlashUnit(session, cameraId)) options.flashMode else CameraFlashMode.OFF
          } else {
            currentFlashMode
          }

      val maxAllowedForFormat =
          if (requestedFormat == StillCaptureFormat.RAW ||
              requestedFormat == StillCaptureFormat.JPEG_RAW) {
            BurstCaptureOptions.MAX_ALLOWED_RAW_FRAMES
          } else {
            BurstCaptureOptions.MAX_ALLOWED_FRAMES
          }
      val boundedMaxFrames = options.maxFrames.coerceIn(1, maxAllowedForFormat)
      val boundedInFlightCaptures =
          if (requestedFormat == StillCaptureFormat.RAW ||
              requestedFormat == StillCaptureFormat.JPEG_RAW) {
            1
          } else {
            options.maxInFlightCaptures.coerceIn(1, 2)
          }
      val boundedInFlightSaves = options.maxInFlightSaves.coerceIn(1, 4)

      val burstId = "burst_${wallClockMs()}_${latestBurstSeq.incrementAndGet()}"
      val tracker =
          ActiveBurstTracker(
              burstId = burstId,
              cameraId = cameraId,
              lensFacing = lensFacing,
              captureFormat = requestedFormat,
              aspectRatio = effectiveAspectRatio,
              rotationDegrees = rotationDegrees,
              flashMode = effectiveFlash,
              maxFrames = boundedMaxFrames,
              maxInFlightCaptures = boundedInFlightCaptures,
              maxInFlightSaves = boundedInFlightSaves,
              startedAtMs = clockMs(),
          )

      burstEventThrottler.reset()
      activeBurst = tracker
      lastBurstStatus = buildBurstStatus(tracker)
      if (stateMachine.current is CameraSessionState.Previewing) {
        stateMachine.tryTransitionTo(CameraSessionState.Capturing(cameraId, lensFacing))
      }
      emitImmediateBurstEvent(buildBurstEvent(tracker))

      tracker.burstJob =
          scope.launch {
            runBurstCaptureLoop(session = session, tracker = tracker)
          }

      buildBurstStatus(tracker)
    }
  }

  /**
   * Requests an active burst sequence to stop scheduling new shutter captures, awaits all
   * in-flight captures and `MediaStore` writes to drain cleanly, and returns [BurstCaptureResult].
   */
  suspend fun stopBurstCapture(): BurstCaptureResult {
    val tracker =
        activeBurst
            ?: throw CameraSessionException("No active burst capture to stop.")
    if (tracker.stopRequested.compareAndSet(false, true)) {
      if (tracker.state == BurstCaptureState.STARTING ||
          tracker.state == BurstCaptureState.CAPTURING) {
        tracker.state = BurstCaptureState.FINISHING
        lastBurstStatus = buildBurstStatus(tracker)
        emitImmediateBurstEvent(buildBurstEvent(tracker))
      }
    }
    return tracker.completionDeferred.await()
  }

  /** Captures a single JPEG photo using the currently bound session. */
  suspend fun captureSmokeJpeg(): SmokeCaptureResult =
      sessionMutex.withLock {
        if (!hasCameraPermission()) {
          throw CameraPermissionException(
              "CAMERA permission must be granted before capturing a photo.",
          )
        }
        val session =
            activeSession
                ?: throw CameraSessionException(
                    "Camera preview must be active before running smoke JPEG capture.",
                )
        val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
        val lensFacing = activeLensFacing ?: "BACK"

        val outputDir = File(appContext.cacheDir, SMOKE_CAPTURE_DIR).apply { mkdirs() }
        val outputFile = File(outputDir, "shutterly_smoke_${System.currentTimeMillis()}.jpg")

        if (stateMachine.current is CameraSessionState.Previewing) {
          stateMachine.tryTransitionTo(CameraSessionState.Capturing(cameraId, lensFacing))
        }

        try {
          val result = session.captureJpegToFile(outputFile)
          if (stateMachine.current is CameraSessionState.Capturing && activeSession === session) {
            stateMachine.tryTransitionTo(CameraSessionState.Previewing(cameraId, lensFacing))
          }
          Log.i(
              TAG,
              "Smoke JPEG saved: path=${result.filePath} ${result.width}x${result.height} " +
                  "bytes=${result.fileSizeBytes} durationMs=${result.captureDurationMs}",
          )
          result
        } catch (t: Throwable) {
          if (stateMachine.current is CameraSessionState.Capturing) {
            if (activeSession === session) {
              stateMachine.tryTransitionTo(CameraSessionState.Previewing(cameraId, lensFacing))
            } else {
              stateMachine.tryTransitionTo(
                  CameraSessionState.Error(
                      code = CameraErrorCode.RECOVERABLE_ERROR,
                      message = t.message ?: "Capture aborted by session change",
                      recoverable = true,
                      cameraId = cameraId,
                  ),
              )
            }
          }
          throw t
        }
      }

  /** Returns the current or most recently finalized video recording status. */
  fun getRecordingStatus(): VideoRecordingStatus {
    val tracker = activeRecording
    if (tracker != null) {
      return buildRecordingStatus(tracker)
    }
    return lastVideoRecordingStatus
        ?: VideoRecordingStatus(
            state = CameraVideoRecordingState.IDLE,
            cameraId = activeCameraId,
            lensFacing = activeLensFacing,
            isRecording = false,
            isPaused = false,
            hasAudio = false,
            audioPermissionGranted = hasAudioPermission(),
            mutedFallback = false,
            elapsedDurationMs = 0L,
            bytesWritten = 0L,
        )
  }

  /**
   * Starts MP4 video recording on the active preview session, rebinding into video-priority
   * fallback mode if the active lens could not bind ImageCapture + VideoCapture simultaneously.
   * Gracefully falls back to silent video when `RECORD_AUDIO` permission is denied.
   */
  suspend fun startRecording(
      options: StartVideoRecordingOptions = StartVideoRecordingOptions(),
  ): VideoRecordingStatus =
      sessionMutex.withLock {
        if (!hasCameraPermission()) {
          throw CameraPermissionException(
              "CAMERA permission must be granted before recording video.",
          )
        }
        if (activeRecording != null || stateMachine.current is CameraSessionState.Recording) {
          throw CameraSessionException("Video recording is already in progress.")
        }
        if (activeBurst != null || stateMachine.current is CameraSessionState.Capturing) {
          throw CameraSessionException("Cannot start video recording while capturing a photo.")
        }
        var session =
            activeSession
                ?: throw CameraSessionException(
                    "Camera preview must be active before recording video.",
                )
        val audioPermitted = hasAudioPermission()
        val withAudio = options.enableAudio && audioPermitted
        val mutedFallback = options.enableAudio && !audioPermitted
        val routePlan =
            if (withAudio) {
              audioInputMonitor.planRouteForRecording(options.audioInputId)
            } else {
              AudioRoutePlan(resolvedInput = null, fallbackToBuiltin = false)
            }
        val desiredAudioSource = routePlan.mediaRecorderAudioSource
        if (!session.hasBoundVideoCapture ||
            (withAudio && session.boundAudioSource != desiredAudioSource)) {
          val config =
              desiredConfig
                  ?: throw CameraSessionException("Camera configuration is unavailable for video bind.")
          val camId = activeCameraId ?: config.cameraId
          val profile = camId?.let(capabilityRegistry::getLensProfile)
          val resolvedVideo = VideoProfileResolver.resolve(camId, currentVideoConfig, profile)
          val videoConfig =
              config.copy(
                  preferVideoOnFallback = true,
                  streamBindingMode =
                      if (resolvedVideo.hdrMode.isTenBitHdr) {
                        StreamBindingMode.VIDEO_ONLY
                      } else {
                        StreamBindingMode.PHOTO_AND_VIDEO
                      },
                  stillOutputFormat = StillCaptureFormat.JPEG,
                  targetStillSize = null,
                  enableImageAnalysis = requiresImageAnalysis(),
                  videoConfig = resolvedVideo,
                  videoAudioSource = desiredAudioSource,
              )
          desiredConfig = videoConfig
          rebindPreservingControlsLocked(videoConfig)
          session =
              activeSession?.takeIf { it.hasBoundVideoCapture }
                  ?: throw CameraSessionException(
                      "VideoCapture is not supported on the active camera.",
                  )
        }

        val cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown"
        val lensFacing = activeLensFacing ?: "BACK"
        if (mutedFallback) {
          Log.w(
              TAG,
              "RECORD_AUDIO permission denied; falling back to silent video recording on cameraId=$cameraId",
          )
        }
        if (withAudio) {
          audioInputMonitor.prepareRoute(routePlan)
        }

        val surfaceRotation =
            if (options.rotationDegrees != null) {
              degreesToSurfaceRotation(options.rotationDegrees)
            } else {
              displayRotationProvider()
            }
        session.setVideoTargetRotation(surfaceRotation)

        val stagingDir = File(appContext.cacheDir, STAGING_VIDEO_DIR).apply { mkdirs() }
        val recordedAtMs = wallClockMs()
        val stagingFile = File(stagingDir, "shutterly_video_${recordedAtMs}.mp4")
        val resolvedInput = routePlan.resolvedInput
        val tracker =
            ActiveRecordingTracker(
                recordingId = latestRecordingId.incrementAndGet(),
                cameraId = cameraId,
                lensFacing = lensFacing,
                stagingFile = stagingFile,
                recordedAtMs = recordedAtMs,
                hasAudio = withAudio,
                audioPermissionGranted = audioPermitted,
                mutedFallback = mutedFallback,
                activeAudioInputId = resolvedInput?.id,
                activeAudioInputName = resolvedInput?.name,
                activeAudioInputType = resolvedInput?.type?.name,
                audioFallbackToBuiltin = routePlan.fallbackToBuiltin,
            )

        videoEventThrottler.reset()
        activeRecording = tracker
        lastVideoRecordingStatus = buildRecordingStatus(tracker)
        if (stateMachine.current is CameraSessionState.Previewing) {
          stateMachine.tryTransitionTo(
              CameraSessionState.Recording(cameraId, lensFacing, isPaused = false),
          )
        }
        emitImmediateVideoEvent(buildRecordingEvent(tracker))

        try {
          val handle =
              session.startVideoRecording(
                  outputFile = stagingFile,
                  withAudioEnabled = withAudio,
                  audioSource = desiredAudioSource,
              ) { hwEvent ->
                handleVideoHardwareEvent(tracker, hwEvent)
              }
          tracker.recordingHandle = handle
        } catch (t: Throwable) {
          activeRecording = null
          audioInputMonitor.releaseRoute()
          stagingFile.delete()
          if (stateMachine.current is CameraSessionState.Recording) {
            if (activeSession === session) {
              stateMachine.tryTransitionTo(CameraSessionState.Previewing(cameraId, lensFacing))
            } else {
              stateMachine.tryTransitionTo(
                  CameraSessionState.Error(
                      code = CameraErrorCode.RECOVERABLE_ERROR,
                      message = t.message ?: "Failed to start video recording",
                      recoverable = true,
                      cameraId = cameraId,
                  ),
              )
            }
          }
          val errorStatus =
              VideoRecordingStatus(
                  state = CameraVideoRecordingState.ERROR,
                  cameraId = cameraId,
                  lensFacing = lensFacing,
                  isRecording = false,
                  isPaused = false,
                  hasAudio = withAudio,
                  audioPermissionGranted = audioPermitted,
                  mutedFallback = mutedFallback,
                  elapsedDurationMs = 0L,
                  bytesWritten = 0L,
                  errorCode = VIDEO_ERROR_START_FAILED,
                  errorMessage = t.message ?: "Failed to start video recording",
              )
          lastVideoRecordingStatus = errorStatus
          emitImmediateVideoEvent(
              VideoRecordingEvent(
                  state = CameraVideoRecordingState.ERROR,
                  cameraId = cameraId,
                  lensFacing = lensFacing,
                  isRecording = false,
                  isPaused = false,
                  hasAudio = withAudio,
                  audioPermissionGranted = audioPermitted,
                  mutedFallback = mutedFallback,
                  elapsedDurationMs = 0L,
                  bytesWritten = 0L,
                  errorCode = VIDEO_ERROR_START_FAILED,
                  errorMessage = errorStatus.errorMessage,
                  timestampMs = clockMs(),
              ),
          )
          tracker.finalizeDeferred.completeExceptionally(t)
          throw t
        }

        buildRecordingStatus(tracker)
      }

  /** Pauses the active video recording. Idempotent if already paused. */
  suspend fun pauseRecording(): VideoRecordingStatus {
    val tracker =
        activeRecording
            ?: throw CameraSessionException("No active video recording to pause.")
    if (tracker.state == CameraVideoRecordingState.FINALIZING ||
        tracker.state == CameraVideoRecordingState.FINALIZED) {
      throw CameraSessionException("Cannot pause video recording while finalizing.")
    }
    if (!tracker.isPaused) {
      tracker.recordingHandle?.pause()
      tracker.isPaused = true
      tracker.state = CameraVideoRecordingState.PAUSED
      lastVideoRecordingStatus = buildRecordingStatus(tracker)
      if (stateMachine.current is CameraSessionState.Recording) {
        stateMachine.tryTransitionTo(
            CameraSessionState.Recording(tracker.cameraId, tracker.lensFacing, isPaused = true),
        )
      }
      emitImmediateVideoEvent(buildRecordingEvent(tracker))
    }
    return buildRecordingStatus(tracker)
  }

  /** Resumes a paused video recording. Idempotent if already recording. */
  suspend fun resumeRecording(): VideoRecordingStatus {
    val tracker =
        activeRecording
            ?: throw CameraSessionException("No active video recording to resume.")
    if (tracker.state == CameraVideoRecordingState.FINALIZING ||
        tracker.state == CameraVideoRecordingState.FINALIZED) {
      throw CameraSessionException("Cannot resume video recording while finalizing.")
    }
    if (tracker.isPaused) {
      tracker.recordingHandle?.resume()
      tracker.isPaused = false
      tracker.state = CameraVideoRecordingState.RECORDING
      lastVideoRecordingStatus = buildRecordingStatus(tracker)
      if (stateMachine.current is CameraSessionState.Recording) {
        stateMachine.tryTransitionTo(
            CameraSessionState.Recording(tracker.cameraId, tracker.lensFacing, isPaused = false),
        )
      }
      emitImmediateVideoEvent(buildRecordingEvent(tracker))
    }
    return buildRecordingStatus(tracker)
  }

  /** Stops the active video recording and awaits final MP4 persistence into `Movies/Shutterly`. */
  suspend fun stopRecording(): VideoRecordingResult {
    val tracker =
        activeRecording
            ?: throw CameraSessionException("No active video recording to stop.")
    if (tracker.stopInvoked.compareAndSet(false, true)) {
      if (tracker.state != CameraVideoRecordingState.FINALIZED &&
          tracker.state != CameraVideoRecordingState.ERROR) {
        tracker.state = CameraVideoRecordingState.FINALIZING
        tracker.isPaused = false
        lastVideoRecordingStatus = buildRecordingStatus(tracker)
        emitImmediateVideoEvent(buildRecordingEvent(tracker))
      }
      tracker.recordingHandle?.stop()
    }
    return tracker.finalizeDeferred.await()
  }

  private suspend fun stopActiveRecordingIfAny() {
    val tracker = activeRecording ?: return
    runCatching {
      if (tracker.stopInvoked.compareAndSet(false, true)) {
        tracker.state = CameraVideoRecordingState.FINALIZING
        tracker.recordingHandle?.stop()
      }
      tracker.finalizeDeferred.await()
    }
  }

  private fun handleVideoHardwareEvent(
      tracker: ActiveRecordingTracker,
      hwEvent: VideoRecordHardwareEvent,
  ) {
    if (activeRecording !== tracker && hwEvent !is VideoRecordHardwareEvent.Finalized) {
      return
    }
    when (hwEvent) {
      is VideoRecordHardwareEvent.Started -> {
        tracker.elapsedDurationMs = hwEvent.elapsedDurationMs
        tracker.bytesWritten = hwEvent.bytesWritten
        if (tracker.state != CameraVideoRecordingState.FINALIZING) {
          tracker.state = CameraVideoRecordingState.RECORDING
          tracker.isPaused = false
          lastVideoRecordingStatus = buildRecordingStatus(tracker)
          emitImmediateVideoEvent(buildRecordingEvent(tracker))
        }
      }
      is VideoRecordHardwareEvent.Status -> {
        tracker.elapsedDurationMs = hwEvent.elapsedDurationMs
        tracker.bytesWritten = hwEvent.bytesWritten
        if (tracker.state == CameraVideoRecordingState.STARTING) {
          tracker.state = CameraVideoRecordingState.RECORDING
        }
        if (tracker.state == CameraVideoRecordingState.RECORDING ||
            tracker.state == CameraVideoRecordingState.PAUSED) {
          lastVideoRecordingStatus = buildRecordingStatus(tracker)
          videoEventThrottler.submit(buildRecordingEvent(tracker))
        }
      }
      is VideoRecordHardwareEvent.Paused -> {
        tracker.elapsedDurationMs = hwEvent.elapsedDurationMs
        tracker.bytesWritten = hwEvent.bytesWritten
        if (tracker.state != CameraVideoRecordingState.FINALIZING) {
          tracker.state = CameraVideoRecordingState.PAUSED
          tracker.isPaused = true
          lastVideoRecordingStatus = buildRecordingStatus(tracker)
          if (stateMachine.current is CameraSessionState.Recording) {
            stateMachine.tryTransitionTo(
                CameraSessionState.Recording(
                    tracker.cameraId,
                    tracker.lensFacing,
                    isPaused = true,
                ),
            )
          }
          emitImmediateVideoEvent(buildRecordingEvent(tracker))
        }
      }
      is VideoRecordHardwareEvent.Resumed -> {
        tracker.elapsedDurationMs = hwEvent.elapsedDurationMs
        tracker.bytesWritten = hwEvent.bytesWritten
        if (tracker.state != CameraVideoRecordingState.FINALIZING) {
          tracker.state = CameraVideoRecordingState.RECORDING
          tracker.isPaused = false
          lastVideoRecordingStatus = buildRecordingStatus(tracker)
          if (stateMachine.current is CameraSessionState.Recording) {
            stateMachine.tryTransitionTo(
                CameraSessionState.Recording(
                    tracker.cameraId,
                    tracker.lensFacing,
                    isPaused = false,
                ),
            )
          }
          emitImmediateVideoEvent(buildRecordingEvent(tracker))
        }
      }
      is VideoRecordHardwareEvent.Finalized -> {
        if (!tracker.finalizeDispatched.compareAndSet(false, true)) {
          return
        }
        tracker.elapsedDurationMs = hwEvent.elapsedDurationMs
        tracker.bytesWritten = hwEvent.bytesWritten
        scope.launch {
          finalizeVideoRecording(tracker, hwEvent)
        }
      }
    }
  }

  private suspend fun finalizeVideoRecording(
      tracker: ActiveRecordingTracker,
      hwEvent: VideoRecordHardwareEvent.Finalized,
  ) {
    try {
      if (hwEvent.hasError) {
        val code = mapVideoFinalizeErrorCode(hwEvent.errorCode)
        val message = hwEvent.errorMessage ?: "Video recording failed (code=${hwEvent.errorCode})"
        val errorStatus =
            VideoRecordingStatus(
                state = CameraVideoRecordingState.ERROR,
                cameraId = tracker.cameraId,
                lensFacing = tracker.lensFacing,
                isRecording = false,
                isPaused = false,
                hasAudio = tracker.hasAudio,
                audioPermissionGranted = tracker.audioPermissionGranted,
                mutedFallback = tracker.mutedFallback,
                elapsedDurationMs = hwEvent.elapsedDurationMs,
                bytesWritten = hwEvent.bytesWritten,
                errorCode = code,
                errorMessage = message,
            )
        clearActiveRecordingAndRestorePreview(tracker, errorStatus)
        emitImmediateVideoEvent(
            VideoRecordingEvent(
                state = CameraVideoRecordingState.ERROR,
                cameraId = tracker.cameraId,
                lensFacing = tracker.lensFacing,
                isRecording = false,
                isPaused = false,
                hasAudio = tracker.hasAudio,
                audioPermissionGranted = tracker.audioPermissionGranted,
                mutedFallback = tracker.mutedFallback,
                elapsedDurationMs = hwEvent.elapsedDurationMs,
                bytesWritten = hwEvent.bytesWritten,
                errorCode = code,
                errorMessage = message,
                timestampMs = clockMs(),
            ),
        )
        tracker.finalizeDeferred.completeExceptionally(CameraSessionException(message))
        return
      }

      val saved =
          mediaRepository.saveRecordedVideo(
              VideoSaveRequest(
                  sourceFile = hwEvent.outputFile,
                  recordedAtMs = tracker.recordedAtMs,
                  durationMs = hwEvent.elapsedDurationMs,
                  hasAudio = tracker.hasAudio,
              ),
          )
      val result =
          VideoRecordingResult(
              mediaUri = saved.mediaUri,
              thumbnailUri = saved.thumbnailUri,
              thumbnailWidth = saved.thumbnailWidth,
              thumbnailHeight = saved.thumbnailHeight,
              displayName = saved.displayName,
              relativePath = saved.relativePath,
              fileSizeBytes = saved.fileSizeBytes,
              width = saved.width,
              height = saved.height,
              durationMs = if (saved.durationMs > 0L) saved.durationMs else hwEvent.elapsedDurationMs,
              hasAudio = saved.hasAudio,
              audioPermissionGranted = tracker.audioPermissionGranted,
              mutedFallback = tracker.mutedFallback,
              recordedAtMs = saved.recordedAtMs,
              cameraId = tracker.cameraId,
              lensFacing = tracker.lensFacing,
              activeAudioInputId = tracker.activeAudioInputId,
              activeAudioInputName = tracker.activeAudioInputName,
              activeAudioInputType = tracker.activeAudioInputType,
              audioFallbackToBuiltin = tracker.audioFallbackToBuiltin,
          )
      val finalizedStatus =
          VideoRecordingStatus(
              state = CameraVideoRecordingState.FINALIZED,
              cameraId = tracker.cameraId,
              lensFacing = tracker.lensFacing,
              isRecording = false,
              isPaused = false,
              hasAudio = result.hasAudio,
              audioPermissionGranted = result.audioPermissionGranted,
              mutedFallback = result.mutedFallback,
              elapsedDurationMs = result.durationMs,
              bytesWritten = result.fileSizeBytes,
              outputUri = result.mediaUri,
              activeAudioInputId = tracker.activeAudioInputId,
              activeAudioInputName = tracker.activeAudioInputName,
              activeAudioInputType = tracker.activeAudioInputType,
              audioFallbackToBuiltin = tracker.audioFallbackToBuiltin,
          )
      clearActiveRecordingAndRestorePreview(tracker, finalizedStatus)
      emitImmediateVideoEvent(
          VideoRecordingEvent(
              state = CameraVideoRecordingState.FINALIZED,
              cameraId = tracker.cameraId,
              lensFacing = tracker.lensFacing,
              isRecording = false,
              isPaused = false,
              hasAudio = result.hasAudio,
              audioPermissionGranted = result.audioPermissionGranted,
              mutedFallback = result.mutedFallback,
              elapsedDurationMs = result.durationMs,
              bytesWritten = result.fileSizeBytes,
              outputUri = result.mediaUri,
              thumbnailUri = result.thumbnailUri,
              timestampMs = clockMs(),
              activeAudioInputId = tracker.activeAudioInputId,
              activeAudioInputName = tracker.activeAudioInputName,
              activeAudioInputType = tracker.activeAudioInputType,
              audioFallbackToBuiltin = tracker.audioFallbackToBuiltin,
          ),
      )
      Log.i(
          TAG,
          "Video saved to MediaStore: uri=${result.mediaUri} ${result.width}x${result.height} " +
              "durationMs=${result.durationMs} hasAudio=${result.hasAudio}",
      )
      tracker.finalizeDeferred.complete(result)
    } catch (t: Throwable) {
      val errorStatus =
          VideoRecordingStatus(
              state = CameraVideoRecordingState.ERROR,
              cameraId = tracker.cameraId,
              lensFacing = tracker.lensFacing,
              isRecording = false,
              isPaused = false,
              hasAudio = tracker.hasAudio,
              audioPermissionGranted = tracker.audioPermissionGranted,
              mutedFallback = tracker.mutedFallback,
              elapsedDurationMs = hwEvent.elapsedDurationMs,
              bytesWritten = hwEvent.bytesWritten,
              errorCode = VIDEO_ERROR_STORAGE_FAILED,
              errorMessage = t.message ?: "Failed to save recorded MP4 video",
          )
      clearActiveRecordingAndRestorePreview(tracker, errorStatus)
      emitImmediateVideoEvent(
          VideoRecordingEvent(
              state = CameraVideoRecordingState.ERROR,
              cameraId = tracker.cameraId,
              lensFacing = tracker.lensFacing,
              isRecording = false,
              isPaused = false,
              hasAudio = tracker.hasAudio,
              audioPermissionGranted = tracker.audioPermissionGranted,
              mutedFallback = tracker.mutedFallback,
              elapsedDurationMs = hwEvent.elapsedDurationMs,
              bytesWritten = hwEvent.bytesWritten,
              errorCode = VIDEO_ERROR_STORAGE_FAILED,
              errorMessage = errorStatus.errorMessage,
              timestampMs = clockMs(),
          ),
      )
      tracker.finalizeDeferred.completeExceptionally(t)
    } finally {
      tracker.stagingFile.delete()
      hwEvent.outputFile.delete()
    }
  }

  private fun clearActiveRecordingAndRestorePreview(
      tracker: ActiveRecordingTracker,
      nextStatus: VideoRecordingStatus,
  ) {
    if (activeRecording === tracker) {
      activeRecording = null
    }
    audioInputMonitor.releaseRoute()
    lastVideoRecordingStatus = nextStatus
    if (stateMachine.current is CameraSessionState.Recording) {
      if (activeSession != null) {
        stateMachine.tryTransitionTo(
            CameraSessionState.Previewing(tracker.cameraId, tracker.lensFacing),
        )
      } else {
        stateMachine.tryTransitionTo(
            CameraSessionState.Error(
                code = CameraErrorCode.RECOVERABLE_ERROR,
                message = nextStatus.errorMessage ?: "Recording ended without active session",
                recoverable = true,
                cameraId = tracker.cameraId,
            ),
        )
      }
    }
  }

  private fun emitImmediateVideoEvent(event: VideoRecordingEvent) {
    videoEventThrottler.reset()
    eventListeners.forEach { it.onVideoRecordingEvent(event) }
  }

  private fun buildRecordingStatus(tracker: ActiveRecordingTracker): VideoRecordingStatus =
      VideoRecordingStatus(
          state = tracker.state,
          cameraId = tracker.cameraId,
          lensFacing = tracker.lensFacing,
          isRecording =
              tracker.state == CameraVideoRecordingState.STARTING ||
                  tracker.state == CameraVideoRecordingState.RECORDING ||
                  tracker.state == CameraVideoRecordingState.PAUSED,
          isPaused = tracker.isPaused,
          hasAudio = tracker.hasAudio,
          audioPermissionGranted = tracker.audioPermissionGranted,
          mutedFallback = tracker.mutedFallback,
          elapsedDurationMs = tracker.elapsedDurationMs,
          bytesWritten = tracker.bytesWritten,
          activeAudioInputId = tracker.activeAudioInputId,
          activeAudioInputName = tracker.activeAudioInputName,
          activeAudioInputType = tracker.activeAudioInputType,
          audioFallbackToBuiltin = tracker.audioFallbackToBuiltin,
      )

  private fun buildRecordingEvent(tracker: ActiveRecordingTracker): VideoRecordingEvent =
      VideoRecordingEvent(
          state = tracker.state,
          cameraId = tracker.cameraId,
          lensFacing = tracker.lensFacing,
          isRecording =
              tracker.state == CameraVideoRecordingState.STARTING ||
                  tracker.state == CameraVideoRecordingState.RECORDING ||
                  tracker.state == CameraVideoRecordingState.PAUSED,
          isPaused = tracker.isPaused,
          hasAudio = tracker.hasAudio,
          audioPermissionGranted = tracker.audioPermissionGranted,
          mutedFallback = tracker.mutedFallback,
          elapsedDurationMs = tracker.elapsedDurationMs,
          bytesWritten = tracker.bytesWritten,
          timestampMs = clockMs(),
          activeAudioInputId = tracker.activeAudioInputId,
          activeAudioInputName = tracker.activeAudioInputName,
          activeAudioInputType = tracker.activeAudioInputType,
          audioFallbackToBuiltin = tracker.audioFallbackToBuiltin,
      )

  private fun mapVideoFinalizeErrorCode(errorCode: Int): String =
      when (errorCode) {
        1 -> "ERROR_UNKNOWN"
        2 -> "ERROR_FILE_SIZE_LIMIT_REACHED"
        3 -> "ERROR_INSUFFICIENT_STORAGE"
        4 -> "ERROR_SOURCE_INACTIVE"
        5 -> "ERROR_INVALID_OUTPUT_OPTIONS"
        6 -> "ERROR_ENCODING_FAILED"
        7 -> "ERROR_RECORDER_ERROR"
        8 -> "ERROR_NO_VALID_DATA"
        9 -> "ERROR_DURATION_LIMIT_REACHED"
        10 -> "ERROR_RECORDING_GARBAGE_COLLECTED"
        else -> "ERROR_VIDEO_$errorCode"
      }

  private suspend fun rebindPreservingControlsLocked(
      config: DesiredPreviewConfig,
  ): CameraPreviewStatus {
    val preservedFlash = currentFlashMode
    val preservedExposure = currentExposureIndex
    val preservedZoom = currentZoomRatio
    val requestId = latestRequestId.incrementAndGet()
    val status =
        bindDesiredConfigLocked(
            config = config,
            requestId = requestId,
            isRecovery = false,
        )
    val reboundSession = activeSession
    if (reboundSession != null) {
      val resolvedId = activeCameraId ?: reboundSession.resolvedCameraId ?: "unknown"
      val range = resolveZoomRange(resolvedId, reboundSession)
      val clampedZoom = preservedZoom.coerceIn(range.min, range.max)
      if (kotlin.math.abs(clampedZoom - currentZoomRatio) > 0.01f) {
        runCatching {
          reboundSession.setZoomRatio(clampedZoom)
          currentZoomRatio = clampedZoom
        }
      }
      if (preservedFlash != CameraFlashMode.OFF) {
        runCatching { applyFlashMode(reboundSession, resolvedId, preservedFlash) }
      }
      if (preservedExposure != 0) {
        runCatching {
          val appliedEv = reboundSession.setExposureCompensationIndex(preservedExposure)
          currentExposureIndex = appliedEv
        }
      }
      applyActiveProControlsBestEffort()
    }
    return status
  }

  private suspend fun bindDesiredConfigLocked(
      config: DesiredPreviewConfig,
      requestId: Long,
      isRecovery: Boolean,
  ): CameraPreviewStatus {
    if (requestId != latestRequestId.get()) {
      return getStatus()
    }
    val lifecycleOwner =
        config.lifecycleOwnerRef.get()
            ?: run {
              stateMachine.tryTransitionTo(
                  CameraSessionState.Error(
                      code = CameraErrorCode.CAMERA_DISABLED,
                      message = "LifecycleOwner is no longer available.",
                      recoverable = false,
                      cameraId = config.cameraId,
                  ),
              )
              throw CameraSessionException("LifecycleOwner is no longer available.")
            }

    if (!isRecovery) {
      stateMachine.tryTransitionTo(
          CameraSessionState.Opening(
              cameraId = config.cameraId,
              lensFacing = config.lensFacing,
          ),
      )
    }

    return withContext(mainDispatcher) {
      if (requestId != latestRequestId.get()) {
        return@withContext getStatus()
      }

      detachCameraStateObserver()
      detachZoomStateObserver()
      detachTelemetryObserver()
      activeSession?.clearImageAnalyzer()
      activeSession = null
      latestLiveTelemetry = null
      lockedFocusDistanceFallback = null
      ensureLifecycleObserver(lifecycleOwner)
      isForegroundActive = backend.isLifecycleAtLeastStarted(lifecycleOwner)

      val session =
          try {
            backend.bindSession(
                lifecycleOwner = lifecycleOwner,
                cameraId = config.cameraId,
                lensFacing = config.lensFacing,
                aspectRatio = config.aspectRatio,
                surfaceProvider = surfaceProvider,
                preferVideoOnFallback = config.preferVideoOnFallback,
                streamBindingMode = config.streamBindingMode,
                stillOutputFormat = config.stillOutputFormat,
                targetStillSize = config.targetStillSize,
                enableImageAnalysis = config.enableImageAnalysis,
                videoConfig = config.videoConfig,
                videoAudioSource = config.videoAudioSource,
            )
          } catch (t: Throwable) {
            if (requestId != latestRequestId.get()) {
              return@withContext getStatus()
            }
            stateMachine.tryTransitionTo(
                CameraSessionState.Error(
                    code = CameraErrorCode.STREAM_CONFIGURATION,
                    message = t.message ?: "Failed to bind CameraX use cases",
                    recoverable = true,
                    cameraId = config.cameraId,
                ),
            )
            throw CameraSessionException("Failed to bind CameraX preview", t)
          }

      if (requestId != latestRequestId.get()) {
        backend.unbindAll()
        return@withContext getStatus()
      }

      val resolvedId = session.resolvedCameraId ?: config.cameraId ?: "unknown"
      activeSession = session
      activeCameraId = resolvedId
      activeLensFacing = config.lensFacing
      val zoomRange = resolveZoomRange(resolvedId, session)
      currentZoomRatio =
          session.getCurrentZoomState()?.zoomRatio ?: 1.0f.coerceIn(zoomRange.min, zoomRange.max)
      currentExposureIndex = 0
      currentFlashMode = CameraFlashMode.OFF
      currentAspectRatio = config.aspectRatio
      reconcileProControlsLocked(resolvedId, currentZoomRatio)

      cameraStateUnsubscribe =
          session.observeCameraState { event ->
            handleCameraHardwareState(session, config, event)
          }
      zoomStateUnsubscribe =
          session.observeZoomState { rawZoom ->
            if (activeSession === session) {
              currentZoomRatio = rawZoom.zoomRatio
              submitZoomChangedEvent(
                  CameraZoomState(
                      cameraId = resolvedId,
                      zoomRatio = rawZoom.zoomRatio,
                      linearZoom = rawZoom.linearZoom,
                      minZoomRatio = rawZoom.minZoomRatio,
                      maxZoomRatio = rawZoom.maxZoomRatio,
                      isFixedFocus =
                          capabilityRegistry.isFixedFocusAtZoom(resolvedId, rawZoom.zoomRatio),
                  ),
              )
              onZoomOrLensStateChanged(session, resolvedId, rawZoom.zoomRatio)
            }
          }
      telemetryUnsubscribe =
          session.observeCaptureTelemetry { telemetry ->
            handleLiveCaptureTelemetry(session, resolvedId, telemetry)
          }

      if (config.enableImageAnalysis && session.hasBoundImageAnalysis) {
        attachFrameAnalyzer(session, resolvedId, config.lensFacing)
      } else {
        monitoringOverlayGeneration.incrementAndGet()
        monitoringOverlaySink?.clear()
      }

      if (stateMachine.current is CameraSessionState.Opening ||
          stateMachine.current is CameraSessionState.Recovering) {
        stateMachine.tryTransitionTo(
            CameraSessionState.Previewing(
                cameraId = resolvedId,
                lensFacing = config.lensFacing,
            ),
        )
      }

      Log.i(
          TAG,
          "Started CameraX preview: cameraId=$resolvedId lensFacing=${config.lensFacing} " +
              "aspectRatio=${config.aspectRatio} surfaceAttached=${surfaceProvider != null}",
      )
      getStatus()
    }
  }

  private fun handleCameraHardwareState(
      session: BoundCameraSession,
      config: DesiredPreviewConfig,
      event: CameraHardwareStateEvent,
  ) {
    if (activeSession !== session || desiredConfig == null) {
      return
    }

    val resolvedId = session.resolvedCameraId ?: config.cameraId ?: "unknown"

    if (event.errorCode != null) {
      val reason = event.errorMessage ?: "Camera error ${event.errorCode}"
      if (!event.isRecoverableError) {
        cancelRecoveryJob()
        stateMachine.tryTransitionTo(
            CameraSessionState.Error(
                code = event.errorCode,
                message = reason,
                recoverable = false,
                cameraId = resolvedId,
            ),
        )
        return
      }

      if (!isForegroundActive) {
        cancelRecoveryJob()
        stateMachine.tryTransitionTo(
            CameraSessionState.Recovering(
                cameraId = resolvedId,
                lensFacing = config.lensFacing,
                reason = reason,
                attempt = 0,
            ),
        )
        return
      }

      val nextAttempt = recoveryAttemptCount + 1
      if (nextAttempt > recoveryDelaysMs.size) {
        cancelRecoveryJob()
        stateMachine.tryTransitionTo(
            CameraSessionState.Error(
                code = CameraErrorCode.RECOVERY_EXHAUSTED,
                message = "Camera recovery exhausted after ${recoveryDelaysMs.size} attempts: $reason",
                recoverable = false,
                cameraId = resolvedId,
            ),
        )
        return
      }

      recoveryAttemptCount = nextAttempt
      stateMachine.tryTransitionTo(
          CameraSessionState.Recovering(
              cameraId = resolvedId,
              lensFacing = config.lensFacing,
              reason = reason,
              attempt = nextAttempt,
          ),
      )
      scheduleRecovery(config, nextAttempt)
      return
    }

    if (event.isOpen) {
      recoveryAttemptCount = 0
      lastClosedInBackground = false
      val cur = stateMachine.current
      if (cur is CameraSessionState.Opening || cur is CameraSessionState.Recovering) {
        stateMachine.tryTransitionTo(
            CameraSessionState.Previewing(
                cameraId = resolvedId,
                lensFacing = config.lensFacing,
            ),
        )
      }
      return
    }

    if (event.isClosed && !isForegroundActive) {
      lastClosedInBackground = true
    }
  }

  private fun scheduleRecovery(config: DesiredPreviewConfig, attempt: Int) {
    cancelRecoveryJob()
    val expectedRequestId = latestRequestId.get()
    val delayMs = recoveryDelaysMs.getOrElse(attempt - 1) { recoveryDelaysMs.lastOrNull() ?: 1000L }

    recoveryJob =
        scope.launch {
          if (delayMs > 0L) {
            delay(delayMs)
          }
          runRecoveryAttempt(config, expectedRequestId, attempt)
        }
  }

  private suspend fun runRecoveryAttempt(
      config: DesiredPreviewConfig,
      expectedRequestId: Long,
      attempt: Int,
  ) {
    try {
      sessionMutex.withLock {
        if (expectedRequestId != latestRequestId.get() ||
            desiredConfig !== config ||
            !isForegroundActive) {
          return@withLock
        }
        bindDesiredConfigLocked(
            config = config,
            requestId = expectedRequestId,
            isRecovery = true,
        )
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (t: Throwable) {
      if (expectedRequestId != latestRequestId.get() || desiredConfig !== config || !isForegroundActive) {
        return
      }
      val nextAttempt = attempt + 1
      if (nextAttempt <= recoveryDelaysMs.size) {
        recoveryAttemptCount = nextAttempt
        stateMachine.tryTransitionTo(
            CameraSessionState.Recovering(
                cameraId = config.cameraId,
                lensFacing = config.lensFacing,
                reason = t.message ?: "Recovery bind failed",
                attempt = nextAttempt,
            ),
        )
        scheduleRecovery(config, nextAttempt)
      } else {
        stateMachine.tryTransitionTo(
            CameraSessionState.Error(
                code = CameraErrorCode.RECOVERY_EXHAUSTED,
                message = t.message ?: "Camera recovery failed after $attempt attempts",
                recoverable = false,
                cameraId = config.cameraId,
            ),
        )
      }
    }
  }

  private fun ensureLifecycleObserver(lifecycleOwner: LifecycleOwner) {
    if (observedLifecycleOwnerRef?.get() === lifecycleOwner && lifecycleUnsubscribe != null) {
      return
    }
    detachLifecycleObserver()
    observedLifecycleOwnerRef = WeakReference(lifecycleOwner)
    lifecycleUnsubscribe =
        backend.registerLifecycleObserver(
            lifecycleOwner = lifecycleOwner,
            callbacks =
                object : SessionLifecycleCallbacks {
                  override fun onForegroundStarted(isResumed: Boolean) {
                    handleForegroundStarted(isResumed)
                  }

                  override fun onBackgroundStopped() {
                    handleBackgroundStopped()
                  }

                  override fun onLifecycleDestroyed() {
                    handleLifecycleDestroyed()
                  }
                },
        )
  }

  private fun handleForegroundStarted(isResumed: Boolean) {
    isForegroundActive = true
    val config = desiredConfig ?: return
    val currentState = stateMachine.current
    val needsRecovery =
        currentState is CameraSessionState.Recovering ||
            (currentState is CameraSessionState.Error && currentState.recoverable) ||
            activeSession == null ||
            (wasStoppedInBackground &&
                lastClosedInBackground &&
                isResumed &&
                currentState !is CameraSessionState.Previewing)

    if (isResumed) {
      wasStoppedInBackground = false
    }

    if (needsRecovery && recoveryJob?.isActive != true) {
      wasStoppedInBackground = false
      lastClosedInBackground = false
      val nextAttempt = 1
      recoveryAttemptCount = nextAttempt
      stateMachine.tryTransitionTo(
          CameraSessionState.Recovering(
              cameraId = activeCameraId ?: config.cameraId,
              lensFacing = config.lensFacing,
              reason = "Foreground lifecycle recovery",
              attempt = nextAttempt,
          ),
      )
      val expectedRequestId = latestRequestId.get()
      recoveryJob = scope.launch { runRecoveryAttempt(config, expectedRequestId, nextAttempt) }
    }
  }

  private fun handleBackgroundStopped() {
    isForegroundActive = false
    cancelRecoveryJob()
    histogramThrottler.reset()
    monitoringOverlayGeneration.incrementAndGet()
    monitoringOverlaySink?.clear()
    if (desiredConfig != null) {
      wasStoppedInBackground = true
    }
  }

  private fun handleLifecycleDestroyed() {
    isForegroundActive = false
    latestRequestId.incrementAndGet()
    cancelRecoveryJob()
    desiredConfig = null
    wasStoppedInBackground = false
    lastClosedInBackground = false
    detachCameraStateObserver()
    detachZoomStateObserver()
    detachTelemetryObserver()
    detachLifecycleObserver()
    activeSession?.clearImageAnalyzer()
    activeRecording?.let { tracker ->
      tracker.recordingHandle?.stop()
      tracker.finalizeDeferred.completeExceptionally(
          CameraSessionException("Camera lifecycle destroyed during video recording."),
      )
      tracker.stagingFile.delete()
    }
    activeRecording = null
    lastVideoRecordingStatus = null
    activeBurst?.let { tracker ->
      tracker.stopRequested.set(true)
      tracker.burstJob?.cancel()
      tracker.completionDeferred.completeExceptionally(
          CameraSessionException("Camera lifecycle destroyed during burst capture."),
      )
    }
    activeBurst = null
    lastBurstStatus = null
    videoEventThrottler.reset()
    proTelemetryThrottler.reset()
    burstEventThrottler.reset()
    histogramThrottler.reset()
    audioInputsThrottler.reset()
    audioInputMonitor.releaseRoute()
    stopAudioMonitor()
    monitoringOverlayGeneration.incrementAndGet()
    monitoringHistogramGeneration.incrementAndGet()
    monitoringOverlaySink?.clear()
    currentMonitoringConfig = MonitoringConfig()
    currentVideoConfig = VideoConfig()
    audioInputMonitor.setPreferredInputId(VideoConfig.DEFAULT_AUDIO_INPUT_ID)
    activeSession = null
    activeCameraId = null
    activeLensFacing = null
    currentZoomRatio = 1.0f
    currentExposureIndex = 0
    currentFlashMode = CameraFlashMode.OFF
    currentAspectRatio = ASPECT_RATIO_4_3
    currentStillConfig = StillCaptureConfig()
    currentProControls = ProControlState()
    latestLiveTelemetry = null
    lockedFocusDistanceFallback = null
    stateMachine.resetToIdle()
  }

  private fun detachCameraStateObserver() {
    cameraStateUnsubscribe?.invoke()
    cameraStateUnsubscribe = null
  }

  private fun detachZoomStateObserver() {
    zoomStateUnsubscribe?.invoke()
    zoomStateUnsubscribe = null
  }

  private fun detachTelemetryObserver() {
    telemetryUnsubscribe?.invoke()
    telemetryUnsubscribe = null
  }

  private fun resolveZoomRange(cameraId: String, session: BoundCameraSession): FloatRangeInfo {
    val rawRange =
        session.getZoomRange() ?: capabilityRegistry.getLensProfile(cameraId)?.zoomRatioRange
            ?: FloatRangeInfo(1.0f, 1.0f)
    val min = rawRange.min
    val max = maxOf(min, rawRange.max)
    return FloatRangeInfo(min, max)
  }

  private fun buildCurrentZoomState(
      cameraId: String,
      session: BoundCameraSession,
      range: FloatRangeInfo,
  ): CameraZoomState =
      buildZoomState(
          cameraId = cameraId,
          session = session,
          range = range,
          fallbackZoom = currentZoomRatio.coerceIn(range.min, range.max),
          fallbackLinear = null,
      )

  private fun buildZoomState(
      cameraId: String,
      session: BoundCameraSession,
      range: FloatRangeInfo,
      fallbackZoom: Float,
      fallbackLinear: Float?,
  ): CameraZoomState {
    val live = session.getCurrentZoomState()
    val min = live?.minZoomRatio ?: range.min
    val max = maxOf(min, live?.maxZoomRatio ?: range.max)
    val zoom = (live?.zoomRatio ?: fallbackZoom).coerceIn(min, max)
    val linear =
        (live?.linearZoom ?: fallbackLinear ?: computeLinearZoom(zoom, FloatRangeInfo(min, max)))
            .coerceIn(0.0f, 1.0f)
    return CameraZoomState(
        cameraId = cameraId,
        zoomRatio = zoom,
        linearZoom = linear,
        minZoomRatio = min,
        maxZoomRatio = max,
        isFixedFocus = capabilityRegistry.isFixedFocusAtZoom(cameraId, zoom),
    )
  }

  private fun computeLinearZoom(zoomRatio: Float, range: FloatRangeInfo): Float {
    if (range.max <= range.min) return 0.0f
    return ((zoomRatio - range.min) / (range.max - range.min)).coerceIn(0.0f, 1.0f)
  }

  private fun computeZoomRatioFromLinear(linearZoom: Float, range: FloatRangeInfo): Float =
      (range.min + (range.max - range.min) * linearZoom.coerceIn(0.0f, 1.0f)).coerceIn(
          range.min,
          range.max,
      )

  private fun submitCameraStateEvent(state: CameraSessionState) {
    val previewActive =
        activeSession != null &&
            (state is CameraSessionState.Previewing ||
                state is CameraSessionState.Capturing ||
                state is CameraSessionState.Recording)
    val cameraId =
        when (state) {
          is CameraSessionState.Opening -> state.cameraId ?: activeCameraId
          is CameraSessionState.Previewing -> state.cameraId
          is CameraSessionState.Capturing -> state.cameraId
          is CameraSessionState.Recording -> state.cameraId
          is CameraSessionState.Recovering -> state.cameraId ?: activeCameraId
          is CameraSessionState.Error -> state.cameraId ?: activeCameraId
          CameraSessionState.Idle -> null
        }
    val facing =
        when (state) {
          is CameraSessionState.Opening -> state.lensFacing
          is CameraSessionState.Previewing -> state.lensFacing
          is CameraSessionState.Capturing -> state.lensFacing
          is CameraSessionState.Recording -> state.lensFacing
          is CameraSessionState.Recovering -> state.lensFacing ?: activeLensFacing
          is CameraSessionState.Error -> activeLensFacing
          CameraSessionState.Idle -> null
        }
    val session = activeSession
    val event =
        CameraStateChangedEvent(
            sessionState = state.stateName,
            isPreviewActive = previewActive,
            activeCameraId = cameraId,
            lensFacing = facing,
            hasAttachedSurface = surfaceProvider != null,
            hasBoundImageCapture = session?.hasBoundImageCapture == true,
            hasBoundVideoCapture = session?.hasBoundVideoCapture == true,
            hasBoundImageAnalysis = session?.hasBoundImageAnalysis == true,
            activeCaptureFormat = (session?.boundOutputFormat ?: currentStillConfig.format).name,
            isFullResStillMode = currentStillConfig.requiresFullResStillBinding,
            errorCode = (state as? CameraSessionState.Error)?.code?.name,
            errorMessage =
                when (state) {
                  is CameraSessionState.Error -> state.message
                  is CameraSessionState.Recovering -> state.reason
                  else -> null
                },
            recoverable = (state as? CameraSessionState.Error)?.recoverable,
            recoveryAttempt = (state as? CameraSessionState.Recovering)?.attempt,
            timestampMs = clockMs(),
        )
    cameraStateThrottler.submit(event)
  }

  private fun submitFocusStateEvent(result: CameraFocusStateResult) {
    focusStateThrottler.submit(
        FocusStateChangedEvent(
            cameraId = result.cameraId,
            state = result.state.name,
            normalizedX = result.normalizedX?.toDouble(),
            normalizedY = result.normalizedY?.toDouble(),
            isFixedFocus = result.isFixedFocus,
            isFocusSuccessful = result.isFocusSuccessful,
            aeMetered = result.aeMetered,
            timestampMs = clockMs(),
        ),
    )
  }

  private fun submitZoomChangedEvent(zoomState: CameraZoomState) {
    zoomThrottler.submit(
        ZoomChangedEvent(
            cameraId = zoomState.cameraId,
            zoomRatio = zoomState.zoomRatio.toDouble(),
            linearZoom = zoomState.linearZoom.toDouble(),
            minZoomRatio = zoomState.minZoomRatio.toDouble(),
            maxZoomRatio = zoomState.maxZoomRatio.toDouble(),
            isFixedFocus = zoomState.isFixedFocus,
            timestampMs = clockMs(),
        ),
    )
  }

  private fun detachLifecycleObserver() {
    lifecycleUnsubscribe?.invoke()
    lifecycleUnsubscribe = null
    observedLifecycleOwnerRef = null
  }

  private fun cancelRecoveryJob() {
    recoveryJob?.cancel()
    recoveryJob = null
  }

  private fun hasFlashUnit(session: BoundCameraSession, cameraId: String): Boolean =
      session.hasFlashUnit() || (capabilityRegistry.getLensProfile(cameraId)?.hasFlashUnit == true)

  private suspend fun applyFlashMode(
      session: BoundCameraSession,
      cameraId: String,
      mode: CameraFlashMode,
  ): CameraFlashState {
    val hasFlash = hasFlashUnit(session, cameraId)
    if (!hasFlash) {
      session.setImageCaptureFlashMode(ImageCapture.FLASH_MODE_OFF)
      currentFlashMode = CameraFlashMode.OFF
      return CameraFlashState(
          cameraId = cameraId,
          requestedMode = mode,
          activeMode = CameraFlashMode.OFF,
          hasFlashUnit = false,
          isTorchEnabled = false,
      )
    }

    try {
      when (mode) {
        CameraFlashMode.OFF -> {
          session.setTorchEnabled(false)
          session.setImageCaptureFlashMode(ImageCapture.FLASH_MODE_OFF)
        }
        CameraFlashMode.AUTO -> {
          session.setTorchEnabled(false)
          session.setImageCaptureFlashMode(ImageCapture.FLASH_MODE_AUTO)
        }
        CameraFlashMode.ON -> {
          session.setTorchEnabled(false)
          session.setImageCaptureFlashMode(ImageCapture.FLASH_MODE_ON)
        }
        CameraFlashMode.TORCH -> {
          session.setImageCaptureFlashMode(ImageCapture.FLASH_MODE_OFF)
          session.setTorchEnabled(true)
        }
      }
    } catch (e: CameraOperationCancelledException) {
      throw CameraSessionException("Flash/torch update cancelled", e)
    }

    currentFlashMode = mode
    return CameraFlashState(
        cameraId = cameraId,
        requestedMode = mode,
        activeMode = mode,
        hasFlashUnit = true,
        isTorchEnabled = mode == CameraFlashMode.TORCH,
    )
  }

  private fun useCaseAspectRatioBucket(aspectRatio: String): String =
      if (aspectRatio == ASPECT_RATIO_16_9) ASPECT_RATIO_16_9 else ASPECT_RATIO_4_3

  private fun buildLensModelLabel(
      cameraId: String,
      focalLengthsMm: List<Float>,
      physicalCameraId: String? = null,
  ): String {
    val focalLabel = focalLengthsMm.firstOrNull()?.let { "${it}mm" } ?: "lens"
    val cameraTag =
        if (physicalCameraId != null && physicalCameraId != cameraId) {
          "$cameraId/$physicalCameraId"
        } else {
          cameraId
        }
    return "Shutterly Camera $cameraTag ($focalLabel)"
  }

  private fun reconcileProControlsLocked(cameraId: String, zoomRatio: Float): Boolean {
    val previous = currentProControls
    val profile = capabilityRegistry.getLensProfile(cameraId)
    val isFixed = capabilityRegistry.isFixedFocusAtZoom(cameraId, zoomRatio)
    val physicalId = resolveActivePhysicalCameraId(cameraId, zoomRatio)
    val next =
        ProControlResolver.resolve(
            current = previous,
            patch = ProControlsPatch(),
            profile = profile,
            isFixedFocusAtActiveZoom = isFixed,
            liveTelemetry = latestLiveTelemetry,
            activePhysicalCameraId = physicalId,
        )
    if (isFixed || next.focusMode == ProControlMode.MANUAL || !next.afLocked) {
      lockedFocusDistanceFallback = null
    }
    currentProControls = next
    return previous != next
  }

  private fun onZoomOrLensStateChanged(
      session: BoundCameraSession,
      cameraId: String,
      zoomRatio: Float,
  ) {
    if (activeSession !== session) return
    val zoomPhysicalId =
        capabilityRegistry.resolvePhysicalSubCameraForZoom(cameraId, zoomRatio)?.cameraId
    if (zoomPhysicalId != null && latestLiveTelemetry?.activePhysicalCameraId != zoomPhysicalId) {
      latestLiveTelemetry = latestLiveTelemetry?.copy(activePhysicalCameraId = null)
    }
    val changed = reconcileProControlsLocked(cameraId, zoomRatio)
    if (changed) {
      val state = currentProControls
      val profile = capabilityRegistry.getLensProfile(cameraId)
      val request =
          ProControlResolver.toCamera2Request(
              state = state,
              profile = profile,
              liveTelemetry = latestLiveTelemetry,
              lockedFocusDistanceFallback = lockedFocusDistanceFallback,
          )
      scope.launch {
        if (activeSession === session) {
          runCatching { session.applyCamera2CaptureRequestOptions(request) }
        }
      }
    }
    submitProTelemetryEvent(cameraId = cameraId, forceImmediate = changed)
    if (!shouldRenderAnyOverlay()) {
      monitoringOverlayGeneration.incrementAndGet()
      monitoringOverlaySink?.clear()
    }
  }

  private fun isActiveCameraFixedFocus(): Boolean {
    val cameraId = activeCameraId ?: activeSession?.resolvedCameraId ?: return false
    return capabilityRegistry.isFixedFocusAtZoom(cameraId, currentZoomRatio)
  }

  private fun shouldRenderAnyOverlay(config: MonitoringConfig = currentMonitoringConfig): Boolean =
      config.zebraEnabled || (config.focusPeakingEnabled && !isActiveCameraFixedFocus())

  /** ImageAnalysis must stay bound while either a monitoring tool or the guided stream needs frames. */
  private fun requiresImageAnalysis(
      monitoringConfig: MonitoringConfig = currentMonitoringConfig,
  ): Boolean = monitoringConfig.requiresImageAnalysis || guidedFrameSink != null

  private fun buildMonitoringStatus(): MonitoringStatus {
    val config = currentMonitoringConfig
    val isFixed = isActiveCameraFixedFocus()
    val attached = activeSession?.hasBoundImageAnalysis == true && config.requiresImageAnalysis
    return MonitoringStatus.fromConfig(
        config = config,
        isAnalyzerAttached = attached,
        isFixedFocus = isFixed,
    )
  }

  private fun buildGuidedFrameStreamStatus(): GuidedFrameStreamStatus {
    val sink = guidedFrameSink
    val budget = guidedFrameBudget
    val stats = budget.snapshot()
    return GuidedFrameStreamStatus(
        isEnabled = sink != null,
        isAnalyzerAttached = sink != null && activeSession?.hasBoundImageAnalysis == true,
        targetFps = budget.targetFps,
        cameraId = activeCameraId,
        lensFacing = activeLensFacing,
        framesDispatched = stats.dispatched,
        framesThrottled = stats.throttled,
        framesDroppedBusy = stats.droppedBusy,
    )
  }

  /**
   * Guided Mode always needs standard JPEG still capture and an `ImageAnalysis` stream. Pro RAW /
   * full-res / HEIF or 10-bit HDR video (VIDEO_ONLY, no ImageCapture) bindings are normalized before
   * the guided analyzer is attached, then the active binding is rebound if its stream policy changed.
   */
  private suspend fun normalizeConfigForGuidedStreamLocked() {
    val normalizedRatio = normalizeAspectRatio(currentStillConfig.aspectRatio)
    val stillWasStandard =
        currentStillConfig.format == StillCaptureFormat.JPEG &&
            !currentStillConfig.proPhotoMode &&
            !currentStillConfig.fullResolution &&
            currentStillConfig.targetResolution == null
    if (!stillWasStandard) {
      currentStillConfig = StillCaptureConfig(aspectRatio = normalizedRatio)
    }
    val videoWasDefault = currentVideoConfig == VideoConfig()
    if (!videoWasDefault) {
      currentVideoConfig = VideoConfig()
      audioInputMonitor.setPreferredInputId(VideoConfig.DEFAULT_AUDIO_INPUT_ID)
    }

    val desired = desiredConfig ?: return
    val cameraId = activeCameraId ?: desired.cameraId
    val updated =
        applyStillPolicyToDesiredConfig(
            desired.copy(
                preferVideoOnFallback = false,
                aspectRatio = normalizedRatio,
                streamBindingMode = StreamBindingMode.PHOTO_AND_VIDEO,
                stillOutputFormat = StillCaptureFormat.JPEG,
                targetStillSize = null,
            ),
            cameraIdOverride = cameraId,
        )
    desiredConfig = updated
    val bindingChanged =
        updated.streamBindingMode != desired.streamBindingMode ||
            updated.stillOutputFormat != desired.stillOutputFormat ||
            updated.targetStillSize != desired.targetStillSize ||
            updated.videoConfig != desired.videoConfig ||
            updated.aspectRatio != desired.aspectRatio ||
            updated.preferVideoOnFallback != desired.preferVideoOnFallback
    if (activeSession != null && bindingChanged) {
      rebindPreservingControlsLocked(updated)
    }
  }

  /**
   * Brings the active binding in line with [requiresImageAnalysis]. Rebinding attaches the analyzer
   * through the normal bind path; when only the analyzer needs detaching we avoid a full rebind if a
   * recording/burst is in flight.
   */
  private suspend fun reconcileImageAnalysisBindingLocked() {
    val needed = requiresImageAnalysis()
    val session = activeSession
    val desired = desiredConfig ?: return
    val updatedDesired = desired.copy(enableImageAnalysis = needed)
    desiredConfig = updatedDesired
    if (session == null) return

    val recordingOrBurstActive =
        activeRecording != null ||
            stateMachine.current is CameraSessionState.Recording ||
            activeBurst != null
    when {
      session.hasBoundImageAnalysis != needed && !recordingOrBurstActive ->
          rebindPreservingControlsLocked(updatedDesired)
      needed && session.hasBoundImageAnalysis ->
          attachFrameAnalyzer(
              session = session,
              cameraId = activeCameraId ?: session.resolvedCameraId ?: "unknown",
              lensFacing = activeLensFacing ?: desired.lensFacing,
          )
      !needed -> session.clearImageAnalyzer()
    }
  }

  private fun attachFrameAnalyzer(
      session: BoundCameraSession,
      cameraId: String,
      lensFacing: String,
  ) {
    val isMirrored = lensFacing.equals("FRONT", ignoreCase = true)
    session.setImageAnalyzer(analyzerExecutorDelegate) { imageProxy ->
      if (activeSession !== session) {
        imageProxy.close()
        return@setImageAnalyzer
      }
      val config = currentMonitoringConfig
      val monitoringNeeded = config.requiresImageAnalysis
      val guidedSink = guidedFrameSink
      if (!monitoringNeeded && guidedSink == null) {
        imageProxy.close()
        return@setImageAnalyzer
      }

      if (guidedSink != null) {
        val budget = guidedFrameBudget
        if (budget.tryAcquire() == FrameAdmission.ADMITTED) {
          try {
            guidedSink.onFrame(
                CameraAnalysisFrame(
                    imageProxy = imageProxy,
                    cameraId = cameraId,
                    lensFacing = lensFacing,
                    rotationDegrees = imageProxy.imageInfo.rotationDegrees,
                    isMirrored = isMirrored,
                    frameTimestampMs = clockMs(),
                ),
            )
          } catch (throwable: Throwable) {
            Log.w(TAG, "Guided frame sink failed: ${throwable.message}", throwable)
          } finally {
            budget.release()
          }
        }
        if (activeSession !== session) {
          imageProxy.close()
          return@setImageAnalyzer
        }
      }

      if (!monitoringNeeded) {
        imageProxy.close()
        return@setImageAnalyzer
      }

      val overlayGenBefore = monitoringOverlayGeneration.get()
      val histogramGenBefore = monitoringHistogramGeneration.get()
      val isFixed = capabilityRegistry.isFixedFocusAtZoom(cameraId, currentZoomRatio)
      val processed =
          monitoringProcessor.processImageProxy(
              imageProxy = imageProxy,
              cameraId = cameraId,
              config = config,
              isFixedFocus = isFixed,
              isMirrored = isMirrored,
          )
      if (activeSession !== session) {
        return@setImageAnalyzer
      }
      processed.histogramEvent?.let { event ->
        if (currentMonitoringConfig.histogramEnabled &&
            monitoringHistogramGeneration.get() == histogramGenBefore) {
          histogramThrottler.submit(event)
        }
      }
      val sink = monitoringOverlaySink
      if (sink != null) {
        val overlayFrame = processed.overlayFrame
        if (overlayFrame != null &&
            monitoringOverlayGeneration.get() == overlayGenBefore &&
            shouldRenderAnyOverlay()) {
          sink.onOverlayFrame(overlayFrame)
        } else if (processed.clearOverlay) {
          sink.clear()
        }
      }
    }
  }

  private suspend fun applyActiveProControlsBestEffort() {
    val session = activeSession ?: return
    val cameraId = activeCameraId ?: session.resolvedCameraId ?: return
    val profile = capabilityRegistry.getLensProfile(cameraId)
    val request =
        ProControlResolver.toCamera2Request(
            state = currentProControls,
            profile = profile,
            liveTelemetry = latestLiveTelemetry,
            lockedFocusDistanceFallback = lockedFocusDistanceFallback,
        )
    if (request.hasAnyOverride) {
      runCatching { session.applyCamera2CaptureRequestOptions(request) }
    }
    submitProTelemetryEvent(cameraId = cameraId, forceImmediate = true)
  }

  private fun handleLiveCaptureTelemetry(
      session: BoundCameraSession,
      cameraId: String,
      telemetry: LiveCaptureTelemetry,
  ) {
    if (activeSession !== session) return
    latestLiveTelemetry = telemetry
    val physicalId =
        telemetry.activePhysicalCameraId ?: resolveActivePhysicalCameraId(cameraId, currentZoomRatio)
    if (currentProControls.activePhysicalCameraId != physicalId) {
      currentProControls = currentProControls.copy(activePhysicalCameraId = physicalId)
    }
    submitProTelemetryEvent(cameraId = cameraId, forceImmediate = false)
  }

  private fun submitProTelemetryEvent(cameraId: String, forceImmediate: Boolean) {
    val state = currentProControls
    val telemetry = latestLiveTelemetry
    val physicalId =
        telemetry?.activePhysicalCameraId
            ?: state.activePhysicalCameraId
            ?: resolveActivePhysicalCameraId(cameraId, currentZoomRatio)
    val effectiveProfile = resolveEffectiveLensProfile(cameraId, currentZoomRatio, physicalId)

    val event =
        ProTelemetryEvent(
            cameraId = cameraId,
            activePhysicalCameraId = physicalId,
            activeFocalLengthMm = effectiveProfile?.focalLengthsMm?.firstOrNull()?.toDouble(),
            activeApertureFNumber = effectiveProfile?.aperturesFNumber?.firstOrNull()?.toDouble(),
            iso = telemetry?.iso ?: state.manualIso,
            shutterSpeedNs = telemetry?.shutterSpeedNs ?: state.manualShutterSpeedNs,
            focusDistanceDiopters =
                (telemetry?.focusDistanceDiopters ?: state.manualFocusDistanceDiopters)?.toDouble(),
            colorTemperature = telemetry?.colorTemperature ?: state.colorTemperatureKelvin,
            afLocked = state.afLocked,
            aeLocked = state.aeLocked,
            isoMode = state.isoMode.name,
            shutterMode = state.shutterMode.name,
            focusMode = state.focusMode.name,
            wbMode = state.wbMode.name,
            isFixedFocus = state.isFixedFocus,
            afState = ProControlResolver.afStateName(telemetry?.afState),
            aeState = ProControlResolver.aeStateName(telemetry?.aeState),
            awbState = ProControlResolver.awbStateName(telemetry?.awbState),
            timestampMs = clockMs(),
        )
    if (forceImmediate) {
      proTelemetryThrottler.reset()
      eventListeners.forEach { it.onProTelemetryChanged(event) }
    } else {
      proTelemetryThrottler.submit(event)
    }
  }

  private fun resolveActivePhysicalCameraId(cameraId: String, zoomRatio: Float): String? {
    val livePhysical = latestLiveTelemetry?.activePhysicalCameraId
    if (!livePhysical.isNullOrBlank()) {
      return livePhysical
    }
    return capabilityRegistry.resolvePhysicalSubCameraForZoom(cameraId, zoomRatio)?.cameraId
  }

  private fun resolveEffectiveLensProfile(
      cameraId: String,
      zoomRatio: Float,
      physicalId: String? = resolveActivePhysicalCameraId(cameraId, zoomRatio),
  ) =
      physicalId?.let { capabilityRegistry.getLensProfile(it) }
          ?: capabilityRegistry.getLensProfile(cameraId)

  private fun inferZoomRatioForPhysicalSubCamera(
      parent: com.shutterly.camera.capabilities.LensCapabilityProfile?,
      sub: com.shutterly.camera.capabilities.LensCapabilityProfile,
  ): Float {
    val parentMin = parent?.zoomRatioRange?.min ?: 1.0f
    val parentMax = parent?.zoomRatioRange?.max ?: 1.0f
    val parentFocal = parent?.focalLengthsMm?.firstOrNull()
    val subFocal = sub.focalLengthsMm.firstOrNull()
    if (parentFocal != null && subFocal != null) {
      return when {
        subFocal < parentFocal - 0.2f -> maxOf(0.6f, parentMin)
        subFocal > parentFocal + 0.2f -> minOf(3.0f, parentMax)
        else -> 1.0f.coerceIn(parentMin, parentMax)
      }
    }
    return 1.0f.coerceIn(parentMin, parentMax)
  }

  private data class StagedStillCapture(
      val cameraId: String,
      val lensFacing: String,
      val format: StillCaptureFormat,
      val aspectRatio: String,
      val flashMode: CameraFlashMode,
      val captureGroupId: String,
      val baseDisplayName: String,
      val capturedAtMs: Long,
      val captureDurationMs: Long,
      val fallbackExif: CapturedPhotoExifMetadata,
      val generateThumbnail: Boolean,
      val primaryFile: File,
      val primaryWidth: Int,
      val primaryHeight: Int,
      val rawFile: File? = null,
      val rawWidth: Int = 0,
      val rawHeight: Int = 0,
      val tempFiles: MutableList<File> = mutableListOf(),
  )

  private fun ensureAudioMonitorActive() {
    if (audioMonitorUnsubscribe != null) return
    audioMonitorUnsubscribe =
        audioInputMonitor.addListener { snapshot ->
          audioInputsThrottler.submit(snapshot)
        }
  }

  private fun stopAudioMonitor() {
    audioMonitorUnsubscribe?.invoke()
    audioMonitorUnsubscribe = null
  }

  private fun applyStillPolicyToDesiredConfig(
      config: DesiredPreviewConfig,
      cameraIdOverride: String?,
  ): DesiredPreviewConfig {
    val analysisEnabled = requiresImageAnalysis()
    val targetCamId = cameraIdOverride ?: config.cameraId
    val profile = targetCamId?.let(capabilityRegistry::getLensProfile)
    val resolvedVideo = VideoProfileResolver.resolve(targetCamId, currentVideoConfig, profile)
    val audioRoute = audioInputMonitor.planRouteForRecording(resolvedVideo.audioInputId)
    if (config.preferVideoOnFallback) {
      return config.copy(
          streamBindingMode =
              if (resolvedVideo.hdrMode.isTenBitHdr) {
                StreamBindingMode.VIDEO_ONLY
              } else {
                StreamBindingMode.PHOTO_AND_VIDEO
              },
          stillOutputFormat = StillCaptureFormat.JPEG,
          targetStillSize = null,
          enableImageAnalysis = analysisEnabled,
          videoConfig = resolvedVideo,
          videoAudioSource = audioRoute.mediaRecorderAudioSource,
      )
    }
    val stillCfg = currentStillConfig
    val streamMode =
        when {
          stillCfg.requiresFullResStillBinding -> StreamBindingMode.STILL_FULL_RES
          resolvedVideo.hdrMode.isTenBitHdr -> StreamBindingMode.VIDEO_ONLY
          else -> StreamBindingMode.PHOTO_AND_VIDEO
        }
    val resolvedSize =
        resolveHardwareTargetSize(
            cameraId = cameraIdOverride,
            aspectRatio = config.aspectRatio,
            requested = stillCfg.targetResolution,
        )
    return config.copy(
        streamBindingMode = streamMode,
        stillOutputFormat = stillCfg.format,
        targetStillSize = resolvedSize,
        enableImageAnalysis = analysisEnabled,
        videoConfig = resolvedVideo,
        videoAudioSource = audioRoute.mediaRecorderAudioSource,
    )
  }

  private fun resolveHardwareTargetSize(
      cameraId: String?,
      aspectRatio: String,
      requested: SizeInfo?,
  ): SizeInfo? {
    if (requested == null) return null
    val rawDevice =
        cameraId?.let { id ->
          capabilityRegistry.getCachedSnapshot()?.cameras?.firstOrNull { it.cameraId == id }
        }
    val resolved =
        StillResolutionSelector.resolveHardwareCaptureSize(rawDevice, aspectRatio, requested)
            ?: return requested
    return SizeInfo(
        width = resolved.captureWidth,
        height = resolved.captureHeight,
        megapixels = resolved.megapixels,
    )
  }

  private fun backendEffectiveFormat(format: StillCaptureFormat): StillCaptureFormat =
      when (format) {
        StillCaptureFormat.HEIF -> StillCaptureFormat.JPEG
        else -> format
      }

  private fun validateStillFormatCapabilityLocked(
      cameraId: String?,
      format: StillCaptureFormat,
      session: BoundCameraSession?,
  ) {
    val profile = cameraId?.let { capabilityRegistry.getLensProfile(it) }
    when (format) {
      StillCaptureFormat.JPEG -> Unit
      StillCaptureFormat.RAW -> {
        if (profile != null && !profile.supportsRaw) {
          throw CameraSessionException("RAW capture is not supported on cameraId=$cameraId.")
        }
        if (session != null && profile == null && !session.supportsRawOutput()) {
          throw CameraSessionException("RAW capture is not supported on the active camera session.")
        }
      }
      StillCaptureFormat.JPEG_RAW -> {
        if (profile != null && !profile.supportsRaw) {
          throw CameraSessionException("JPEG+RAW capture is not supported on cameraId=$cameraId.")
        }
        if (session != null && profile == null && !session.supportsSimultaneousRawJpeg()) {
          throw CameraSessionException(
              "Simultaneous JPEG+RAW capture is not supported on the active camera session.",
          )
        }
      }
      StillCaptureFormat.HEIF -> {
        if (profile == null || !profile.supportsHeif) {
          throw CameraSessionException("HEIF capture is not supported on cameraId=$cameraId.")
        }
      }
    }
  }

  private suspend fun executeStillCaptureToStagingAndPersist(
      session: BoundCameraSession,
      cameraId: String,
      lensFacing: String,
      format: StillCaptureFormat,
      aspectRatio: String,
      rotationDegrees: Int,
      flashMode: CameraFlashMode,
      captureGroupId: String,
      generateThumbnail: Boolean,
      fileSuffix: String = "",
      onShutter: (() -> Unit)? = null,
  ): PhotoCaptureResult {
    val staged =
        captureStillToStaging(
            session = session,
            cameraId = cameraId,
            lensFacing = lensFacing,
            format = format,
            aspectRatio = aspectRatio,
            rotationDegrees = rotationDegrees,
            flashMode = flashMode,
            captureGroupId = captureGroupId,
            generateThumbnail = generateThumbnail,
            fileSuffix = fileSuffix,
            onShutter = onShutter,
        )
    return persistStagedStillCapture(staged)
  }

  private suspend fun captureStillToStaging(
      session: BoundCameraSession,
      cameraId: String,
      lensFacing: String,
      format: StillCaptureFormat,
      aspectRatio: String,
      rotationDegrees: Int,
      flashMode: CameraFlashMode,
      captureGroupId: String,
      generateThumbnail: Boolean,
      fileSuffix: String = "",
      onShutter: (() -> Unit)? = null,
  ): StagedStillCapture {
    val stagingDir = File(appContext.cacheDir, STAGING_CAPTURE_DIR).apply { mkdirs() }
    val capturedAtMs = wallClockMs()
    val baseDisplayName = formatBaseDisplayName(capturedAtMs, fileSuffix)
    val tempFiles = mutableListOf<File>()

    val physicalId = resolveActivePhysicalCameraId(cameraId, currentZoomRatio)
    val effectiveLensProfile = resolveEffectiveLensProfile(cameraId, currentZoomRatio, physicalId)
    val fallbackExif =
        buildFallbackExif(
            cameraId = cameraId,
            physicalId = physicalId,
            effectiveLensProfile = effectiveLensProfile,
            rotationDegrees = rotationDegrees,
            capturedAtMs = capturedAtMs,
        )

    return try {
      when (format) {
        StillCaptureFormat.JPEG,
        StillCaptureFormat.HEIF -> {
          val jpegTempFile =
              File(stagingDir, "shutterly_capture_${capturedAtMs}${fileSuffix}.jpg").also {
                tempFiles.add(it)
              }
          val rawCapture = session.captureJpegToFile(jpegTempFile, onShutter)
          StagedStillCapture(
              cameraId = cameraId,
              lensFacing = lensFacing,
              format = format,
              aspectRatio = aspectRatio,
              flashMode = flashMode,
              captureGroupId = captureGroupId,
              baseDisplayName = baseDisplayName,
              capturedAtMs = capturedAtMs,
              captureDurationMs = rawCapture.captureDurationMs,
              fallbackExif = fallbackExif,
              generateThumbnail = generateThumbnail,
              primaryFile = jpegTempFile,
              primaryWidth = rawCapture.width,
              primaryHeight = rawCapture.height,
              tempFiles = tempFiles,
          )
        }
        StillCaptureFormat.RAW -> {
          val dngTempFile =
              File(stagingDir, "shutterly_capture_${capturedAtMs}${fileSuffix}.dng").also {
                tempFiles.add(it)
              }
          val description =
              DngMetadataFormatter.buildDescription(
                  cameraId = cameraId,
                  physicalCameraId = physicalId,
                  focalLengthMm = effectiveLensProfile?.focalLengthsMm?.firstOrNull(),
                  apertureFNumber = effectiveLensProfile?.aperturesFNumber?.firstOrNull(),
                  capturedAtMs = capturedAtMs,
              )
          val rawCapture =
              session.captureRawToFile(
                  outputFile = dngTempFile,
                  rotationDegrees = rotationDegrees,
                  description = description,
                  onShutter = onShutter,
              )
          StagedStillCapture(
              cameraId = cameraId,
              lensFacing = lensFacing,
              format = format,
              aspectRatio = aspectRatio,
              flashMode = flashMode,
              captureGroupId = captureGroupId,
              baseDisplayName = baseDisplayName,
              capturedAtMs = capturedAtMs,
              captureDurationMs = rawCapture.captureDurationMs,
              fallbackExif = fallbackExif,
              generateThumbnail = generateThumbnail,
              primaryFile = dngTempFile,
              primaryWidth = rawCapture.width,
              primaryHeight = rawCapture.height,
              tempFiles = tempFiles,
          )
        }
        StillCaptureFormat.JPEG_RAW -> {
          val dngTempFile =
              File(stagingDir, "shutterly_capture_${capturedAtMs}${fileSuffix}.dng").also {
                tempFiles.add(it)
              }
          val jpegTempFile =
              File(stagingDir, "shutterly_capture_${capturedAtMs}${fileSuffix}.jpg").also {
                tempFiles.add(it)
              }
          val pairCapture =
              session.captureRawAndJpegToFiles(
                  rawOutputFile = dngTempFile,
                  jpegOutputFile = jpegTempFile,
                  onShutter = onShutter,
              )
          StagedStillCapture(
              cameraId = cameraId,
              lensFacing = lensFacing,
              format = format,
              aspectRatio = aspectRatio,
              flashMode = flashMode,
              captureGroupId = captureGroupId,
              baseDisplayName = baseDisplayName,
              capturedAtMs = capturedAtMs,
              captureDurationMs = pairCapture.captureDurationMs,
              fallbackExif = fallbackExif,
              generateThumbnail = generateThumbnail,
              primaryFile = jpegTempFile,
              primaryWidth = pairCapture.jpegWidth,
              primaryHeight = pairCapture.jpegHeight,
              rawFile = dngTempFile,
              rawWidth = pairCapture.rawWidth,
              rawHeight = pairCapture.rawHeight,
              tempFiles = tempFiles,
          )
        }
      }
    } catch (t: Throwable) {
      tempFiles.forEach { runCatching { it.delete() } }
      throw t
    }
  }

  private suspend fun persistStagedStillCapture(staged: StagedStillCapture): PhotoCaptureResult {
    return try {
      withContext(ioDispatcher) {
        when (staged.format) {
          StillCaptureFormat.JPEG -> {
            val cropped =
                jpegCropper.cropToAspectRatioIfNeeded(
                    sourceFile = staged.primaryFile,
                    targetAspectRatio = staged.aspectRatio,
                    fallbackWidth = staged.primaryWidth,
                    fallbackHeight = staged.primaryHeight,
                )
            if (cropped.file != staged.primaryFile) {
              staged.tempFiles.add(cropped.file)
            }
            val saved =
                mediaRepository.saveCapturedPhoto(
                    PhotoSaveRequest(
                        sourceFile = cropped.file,
                        displayName = "${staged.baseDisplayName}.jpg",
                        capturedAtMs = staged.capturedAtMs,
                        mimeType = PhotoSaveRequest.MIME_TYPE_JPEG,
                        width = cropped.width,
                        height = cropped.height,
                        fallbackExif = staged.fallbackExif,
                        generateThumbnail = staged.generateThumbnail,
                        captureGroupId = staged.captureGroupId,
                    ),
                )
            PhotoCaptureResult(
                mediaUri = saved.mediaUri,
                thumbnailUri = saved.thumbnailUri,
                thumbnailWidth = saved.thumbnailWidth,
                thumbnailHeight = saved.thumbnailHeight,
                displayName = saved.displayName,
                relativePath = saved.relativePath,
                fileSizeBytes = saved.fileSizeBytes,
                width = saved.width,
                height = saved.height,
                captureDurationMs = staged.captureDurationMs,
                capturedAtMs = saved.capturedAtMs,
                cameraId = staged.cameraId,
                lensFacing = staged.lensFacing,
                aspectRatio = staged.aspectRatio,
                flashMode = staged.flashMode,
                exif = saved.exif,
                mimeType = PhotoSaveRequest.MIME_TYPE_JPEG,
                captureFormat = StillCaptureFormat.JPEG,
                captureGroupId = staged.captureGroupId,
            )
          }
          StillCaptureFormat.HEIF -> {
            val cropped =
                jpegCropper.cropToAspectRatioIfNeeded(
                    sourceFile = staged.primaryFile,
                    targetAspectRatio = staged.aspectRatio,
                    fallbackWidth = staged.primaryWidth,
                    fallbackHeight = staged.primaryHeight,
                )
            if (cropped.file != staged.primaryFile) {
              staged.tempFiles.add(cropped.file)
            }
            val heifFile =
                File(
                        staged.primaryFile.parentFile,
                        "${staged.primaryFile.nameWithoutExtension}.heic",
                    )
                    .also { staged.tempFiles.add(it) }
            val encoded = heifEncoder.encodeJpegToHeif(cropped.file, heifFile)
            val saved =
                mediaRepository.saveCapturedPhoto(
                    PhotoSaveRequest(
                        sourceFile = encoded.file,
                        displayName = "${staged.baseDisplayName}.heic",
                        capturedAtMs = staged.capturedAtMs,
                        mimeType = PhotoSaveRequest.MIME_TYPE_HEIC,
                        width = encoded.width,
                        height = encoded.height,
                        fallbackExif = staged.fallbackExif,
                        generateThumbnail = staged.generateThumbnail,
                        captureGroupId = staged.captureGroupId,
                    ),
                )
            PhotoCaptureResult(
                mediaUri = saved.mediaUri,
                thumbnailUri = saved.thumbnailUri,
                thumbnailWidth = saved.thumbnailWidth,
                thumbnailHeight = saved.thumbnailHeight,
                displayName = saved.displayName,
                relativePath = saved.relativePath,
                fileSizeBytes = saved.fileSizeBytes,
                width = saved.width,
                height = saved.height,
                captureDurationMs = staged.captureDurationMs,
                capturedAtMs = saved.capturedAtMs,
                cameraId = staged.cameraId,
                lensFacing = staged.lensFacing,
                aspectRatio = staged.aspectRatio,
                flashMode = staged.flashMode,
                exif = saved.exif,
                mimeType = PhotoSaveRequest.MIME_TYPE_HEIC,
                captureFormat = StillCaptureFormat.HEIF,
                captureGroupId = staged.captureGroupId,
            )
          }
          StillCaptureFormat.RAW -> {
            val saved =
                mediaRepository.saveCapturedPhoto(
                    PhotoSaveRequest(
                        sourceFile = staged.primaryFile,
                        displayName = "${staged.baseDisplayName}.dng",
                        capturedAtMs = staged.capturedAtMs,
                        mimeType = PhotoSaveRequest.MIME_TYPE_DNG,
                        width = staged.primaryWidth,
                        height = staged.primaryHeight,
                        fallbackExif = staged.fallbackExif,
                        generateThumbnail = staged.generateThumbnail,
                        captureGroupId = staged.captureGroupId,
                    ),
                )
            PhotoCaptureResult(
                mediaUri = saved.mediaUri,
                thumbnailUri = saved.thumbnailUri,
                thumbnailWidth = saved.thumbnailWidth,
                thumbnailHeight = saved.thumbnailHeight,
                displayName = saved.displayName,
                relativePath = saved.relativePath,
                fileSizeBytes = saved.fileSizeBytes,
                width = saved.width,
                height = saved.height,
                captureDurationMs = staged.captureDurationMs,
                capturedAtMs = saved.capturedAtMs,
                cameraId = staged.cameraId,
                lensFacing = staged.lensFacing,
                aspectRatio = staged.aspectRatio,
                flashMode = staged.flashMode,
                exif = saved.exif,
                mimeType = PhotoSaveRequest.MIME_TYPE_DNG,
                captureFormat = StillCaptureFormat.RAW,
                captureGroupId = staged.captureGroupId,
                rawMediaUri = saved.mediaUri,
                rawDisplayName = saved.displayName,
                rawFileSizeBytes = saved.fileSizeBytes,
                rawWidth = saved.width,
                rawHeight = saved.height,
            )
          }
          StillCaptureFormat.JPEG_RAW -> {
            val rawFile =
                staged.rawFile
                    ?: throw CameraSessionException("Missing RAW staging file for JPEG+RAW pair.")
            val cropped =
                jpegCropper.cropToAspectRatioIfNeeded(
                    sourceFile = staged.primaryFile,
                    targetAspectRatio = staged.aspectRatio,
                    fallbackWidth = staged.primaryWidth,
                    fallbackHeight = staged.primaryHeight,
                )
            if (cropped.file != staged.primaryFile) {
              staged.tempFiles.add(cropped.file)
            }
            val (savedJpeg, savedRaw) =
                mediaRepository.savePhotoPair(
                    primaryRequest =
                        PhotoSaveRequest(
                            sourceFile = cropped.file,
                            displayName = "${staged.baseDisplayName}.jpg",
                            capturedAtMs = staged.capturedAtMs,
                            mimeType = PhotoSaveRequest.MIME_TYPE_JPEG,
                            width = cropped.width,
                            height = cropped.height,
                            fallbackExif = staged.fallbackExif,
                            generateThumbnail = staged.generateThumbnail,
                            captureGroupId = staged.captureGroupId,
                        ),
                    rawRequest =
                        PhotoSaveRequest(
                            sourceFile = rawFile,
                            displayName = "${staged.baseDisplayName}.dng",
                            capturedAtMs = staged.capturedAtMs,
                            mimeType = PhotoSaveRequest.MIME_TYPE_DNG,
                            width = staged.rawWidth,
                            height = staged.rawHeight,
                            fallbackExif = staged.fallbackExif,
                            generateThumbnail = false,
                            captureGroupId = staged.captureGroupId,
                        ),
                )
            PhotoCaptureResult(
                mediaUri = savedJpeg.mediaUri,
                thumbnailUri = savedJpeg.thumbnailUri,
                thumbnailWidth = savedJpeg.thumbnailWidth,
                thumbnailHeight = savedJpeg.thumbnailHeight,
                displayName = savedJpeg.displayName,
                relativePath = savedJpeg.relativePath,
                fileSizeBytes = savedJpeg.fileSizeBytes,
                width = savedJpeg.width,
                height = savedJpeg.height,
                captureDurationMs = staged.captureDurationMs,
                capturedAtMs = savedJpeg.capturedAtMs,
                cameraId = staged.cameraId,
                lensFacing = staged.lensFacing,
                aspectRatio = staged.aspectRatio,
                flashMode = staged.flashMode,
                exif = savedJpeg.exif,
                mimeType = PhotoSaveRequest.MIME_TYPE_JPEG,
                captureFormat = StillCaptureFormat.JPEG_RAW,
                captureGroupId = staged.captureGroupId,
                rawMediaUri = savedRaw.mediaUri,
                rawDisplayName = savedRaw.displayName,
                rawFileSizeBytes = savedRaw.fileSizeBytes,
                rawWidth = savedRaw.width,
                rawHeight = savedRaw.height,
            )
          }
        }
      }
    } finally {
      staged.tempFiles.forEach { runCatching { it.delete() } }
    }
  }

  private fun buildFallbackExif(
      cameraId: String,
      physicalId: String?,
      effectiveLensProfile: com.shutterly.camera.capabilities.LensCapabilityProfile?,
      rotationDegrees: Int,
      capturedAtMs: Long,
  ): CapturedPhotoExifMetadata {
    val effectiveIso = latestLiveTelemetry?.iso ?: currentProControls.manualIso
    val effectiveShutterNs =
        latestLiveTelemetry?.shutterSpeedNs ?: currentProControls.manualShutterSpeedNs
    return CapturedPhotoExifMetadata(
        orientation = ExifMetadataPreserver.exifOrientationFromRotationDegrees(rotationDegrees),
        timestampMs = capturedAtMs,
        focalLengthMm = effectiveLensProfile?.focalLengthsMm?.firstOrNull(),
        apertureFNumber = effectiveLensProfile?.aperturesFNumber?.firstOrNull(),
        iso = effectiveIso,
        exposureTimeNs = effectiveShutterNs,
        make = Build.MANUFACTURER?.takeIf(String::isNotBlank),
        model = Build.MODEL?.takeIf(String::isNotBlank),
        lensModel =
            effectiveLensProfile?.let {
              buildLensModelLabel(cameraId, it.focalLengthsMm, physicalId)
            },
        software = ExifMetadataPreserver.DEFAULT_SOFTWARE,
    )
  }

  private fun nextCaptureGroupId(timestampMs: Long): String =
      "cap_${timestampMs}_${latestCaptureGroupSeq.incrementAndGet()}"

  private fun formatBaseDisplayName(timestampMs: Long, suffix: String = ""): String {
    val formatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
    return "SHT_${formatter.format(Date(timestampMs))}${suffix}"
  }

  private suspend fun runBurstCaptureLoop(
      session: BoundCameraSession,
      tracker: ActiveBurstTracker,
  ) {
    val captureSlots = Semaphore(tracker.maxInFlightCaptures)
    val saveSlots = Semaphore(tracker.maxInFlightSaves)
    val saveJobs = mutableListOf<Job>()

    try {
      tracker.state = BurstCaptureState.CAPTURING
      lastBurstStatus = buildBurstStatus(tracker)
      emitImmediateBurstEvent(buildBurstEvent(tracker))

      var frameIndex = 0
      while (!tracker.stopRequested.get() &&
          frameIndex < tracker.maxFrames &&
          activeSession === session) {
        // Backpressure: suspend hardware capture if persistence queue reached its in-flight budget.
        saveSlots.acquire()
        if (tracker.stopRequested.get() || activeSession !== session) {
          saveSlots.release()
          break
        }
        captureSlots.acquire()
        if (tracker.stopRequested.get() || activeSession !== session) {
          captureSlots.release()
          saveSlots.release()
          break
        }

        val currentIndex = frameIndex++
        tracker.inFlightCaptures.incrementAndGet()
        val staged =
            try {
              captureStillToStaging(
                  session = session,
                  cameraId = tracker.cameraId,
                  lensFacing = tracker.lensFacing,
                  format = tracker.captureFormat,
                  aspectRatio = tracker.aspectRatio,
                  rotationDegrees = tracker.rotationDegrees,
                  flashMode = tracker.flashMode,
                  captureGroupId = tracker.burstId,
                  generateThumbnail = true,
                  fileSuffix = "_B${String.format(Locale.US, "%02d", currentIndex + 1)}",
                  onShutter = {
                    val shutterEvent =
                        ShutterEvent(
                            cameraId = tracker.cameraId,
                            lensFacing = tracker.lensFacing,
                            aspectRatio = tracker.aspectRatio,
                            flashMode = tracker.flashMode.name,
                            timestampMs = clockMs(),
                        )
                    eventListeners.forEach { listener -> listener.onShutter(shutterEvent) }
                  },
              )
            } catch (t: Throwable) {
              tracker.inFlightCaptures.decrementAndGet()
              captureSlots.release()
              saveSlots.release()
              tracker.failedFrames.incrementAndGet()
              tracker.errorMessage = t.message
              lastBurstStatus = buildBurstStatus(tracker)
              burstEventThrottler.submit(buildBurstEvent(tracker))
              if (activeSession !== session || t is CancellationException) {
                break
              }
              continue
            }

        tracker.inFlightCaptures.decrementAndGet()
        captureSlots.release()
        tracker.framesCaptured.incrementAndGet()
        tracker.inFlightSaves.incrementAndGet()
        lastBurstStatus = buildBurstStatus(tracker)
        burstEventThrottler.submit(buildBurstEvent(tracker))

        val saveJob =
            scope.launch(ioDispatcher) {
              try {
                val saved = persistStagedStillCapture(staged)
                tracker.savedItems[currentIndex] = saved
                tracker.framesSaved.incrementAndGet()
                tracker.latestMediaUri = saved.mediaUri
                if (saved.thumbnailUri != null) {
                  tracker.latestThumbnailUri = saved.thumbnailUri
                }
              } catch (t: Throwable) {
                tracker.failedFrames.incrementAndGet()
                tracker.errorMessage = t.message
              } finally {
                tracker.inFlightSaves.decrementAndGet()
                saveSlots.release()
                lastBurstStatus = buildBurstStatus(tracker)
                burstEventThrottler.submit(buildBurstEvent(tracker))
              }
            }
        saveJobs.add(saveJob)
      }

      if (tracker.state == BurstCaptureState.CAPTURING) {
        tracker.state = BurstCaptureState.FINISHING
        lastBurstStatus = buildBurstStatus(tracker)
        emitImmediateBurstEvent(buildBurstEvent(tracker))
      }

      saveJobs.joinAll()

      val finalState =
          if (tracker.stopRequested.get() && tracker.framesCaptured.get() < tracker.maxFrames) {
            BurstCaptureState.CANCELLED
          } else if (tracker.framesSaved.get() == 0 && tracker.failedFrames.get() > 0) {
            BurstCaptureState.ERROR
          } else {
            BurstCaptureState.COMPLETED
          }
      tracker.state = finalState
      val finalStatus = buildBurstStatus(tracker)
      if (activeBurst === tracker) {
        activeBurst = null
      }
      lastBurstStatus = finalStatus
      if (stateMachine.current is CameraSessionState.Capturing) {
        if (activeSession === session) {
          stateMachine.tryTransitionTo(CameraSessionState.Previewing(tracker.cameraId, tracker.lensFacing))
        }
      }
      emitImmediateBurstEvent(buildBurstEvent(tracker))

      val orderedItems =
          tracker.savedItems.entries.sortedBy { it.key }.map { it.value }
      val result =
          BurstCaptureResult(
              burstId = tracker.burstId,
              state = finalState,
              cameraId = tracker.cameraId,
              lensFacing = tracker.lensFacing,
              captureFormat = tracker.captureFormat,
              framesRequested = tracker.maxFrames,
              framesCaptured = tracker.framesCaptured.get(),
              framesSaved = tracker.framesSaved.get(),
              failedFrames = tracker.failedFrames.get(),
              durationMs = (clockMs() - tracker.startedAtMs).coerceAtLeast(0L),
              items = orderedItems,
          )
      tracker.completionDeferred.complete(result)
    } catch (ce: CancellationException) {
      saveJobs.forEach { it.cancel() }
      if (activeBurst === tracker) {
        activeBurst = null
      }
      tracker.state = BurstCaptureState.CANCELLED
      lastBurstStatus = buildBurstStatus(tracker)
      if (stateMachine.current is CameraSessionState.Capturing && activeSession === session) {
        stateMachine.tryTransitionTo(CameraSessionState.Previewing(tracker.cameraId, tracker.lensFacing))
      }
      tracker.completionDeferred.completeExceptionally(ce)
      throw ce
    } catch (t: Throwable) {
      saveJobs.joinAll()
      if (activeBurst === tracker) {
        activeBurst = null
      }
      tracker.state = BurstCaptureState.ERROR
      tracker.errorMessage = t.message
      lastBurstStatus = buildBurstStatus(tracker)
      if (stateMachine.current is CameraSessionState.Capturing && activeSession === session) {
        stateMachine.tryTransitionTo(CameraSessionState.Previewing(tracker.cameraId, tracker.lensFacing))
      }
      emitImmediateBurstEvent(buildBurstEvent(tracker))
      tracker.completionDeferred.completeExceptionally(t)
    }
  }

  private suspend fun stopBurstCaptureIfAny() {
    val tracker = activeBurst ?: return
    runCatching {
      tracker.stopRequested.set(true)
      tracker.completionDeferred.await()
    }
  }

  private fun buildBurstStatus(tracker: ActiveBurstTracker): BurstCaptureStatus =
      BurstCaptureStatus(
          burstId = tracker.burstId,
          state = tracker.state,
          cameraId = tracker.cameraId,
          lensFacing = tracker.lensFacing,
          captureFormat = tracker.captureFormat,
          isActive =
              tracker.state == BurstCaptureState.STARTING ||
                  tracker.state == BurstCaptureState.CAPTURING ||
                  tracker.state == BurstCaptureState.FINISHING,
          framesCaptured = tracker.framesCaptured.get(),
          framesSaved = tracker.framesSaved.get(),
          failedFrames = tracker.failedFrames.get(),
          inFlightCaptures = tracker.inFlightCaptures.get(),
          inFlightSaves = tracker.inFlightSaves.get(),
          maxFrames = tracker.maxFrames,
          latestMediaUri = tracker.latestMediaUri,
          latestThumbnailUri = tracker.latestThumbnailUri,
          errorMessage = tracker.errorMessage,
      )

  private fun buildBurstEvent(tracker: ActiveBurstTracker): BurstCaptureEvent =
      BurstCaptureEvent(
          burstId = tracker.burstId,
          state = tracker.state,
          cameraId = tracker.cameraId,
          lensFacing = tracker.lensFacing,
          captureFormat = tracker.captureFormat,
          isActive =
              tracker.state == BurstCaptureState.STARTING ||
                  tracker.state == BurstCaptureState.CAPTURING ||
                  tracker.state == BurstCaptureState.FINISHING,
          framesCaptured = tracker.framesCaptured.get(),
          framesSaved = tracker.framesSaved.get(),
          failedFrames = tracker.failedFrames.get(),
          inFlightCaptures = tracker.inFlightCaptures.get(),
          inFlightSaves = tracker.inFlightSaves.get(),
          maxFrames = tracker.maxFrames,
          latestMediaUri = tracker.latestMediaUri,
          latestThumbnailUri = tracker.latestThumbnailUri,
          errorMessage = tracker.errorMessage,
          timestampMs = clockMs(),
      )

  private fun emitImmediateBurstEvent(event: BurstCaptureEvent) {
    burstEventThrottler.reset()
    eventListeners.forEach { it.onBurstCaptureEvent(event) }
  }

  private fun normalizeAspectRatio(aspectRatio: String?): String =
      when (aspectRatio) {
        ASPECT_RATIO_16_9 -> ASPECT_RATIO_16_9
        ASPECT_RATIO_1_1 -> ASPECT_RATIO_1_1
        ASPECT_RATIO_FULL -> ASPECT_RATIO_FULL
        else -> ASPECT_RATIO_4_3
      }

  companion object {
    private const val TAG = "ShutterlyCameraSession"
    private const val SMOKE_CAPTURE_DIR = "smoke_captures"
    private const val STAGING_CAPTURE_DIR = "staging_captures"
    private const val STAGING_VIDEO_DIR = "staging_videos"
    private const val VIDEO_ERROR_START_FAILED = "ERROR_VIDEO_START_FAILED"
    private const val VIDEO_ERROR_STORAGE_FAILED = "ERROR_VIDEO_STORAGE_FAILED"
    private const val DEFAULT_EVENT_THROTTLE_MS = 50L
    private const val DEFAULT_HISTOGRAM_THROTTLE_MS = 100L
    private const val DEFAULT_FOCUS_AUTO_CANCEL_SECONDS = 5L

    const val ASPECT_RATIO_4_3 = "4:3"
    const val ASPECT_RATIO_16_9 = "16:9"
    const val ASPECT_RATIO_1_1 = "1:1"
    const val ASPECT_RATIO_FULL = "full"

    private val DEFAULT_RECOVERY_DELAYS_MS = listOf(250L, 500L, 1000L)

    fun normalizeQuarterTurnDegrees(degrees: Int): Int {
      val normalized = ((degrees % 360) + 360) % 360
      return when {
        normalized in 45 until 135 -> 90
        normalized in 135 until 225 -> 180
        normalized in 225 until 315 -> 270
        else -> 0
      }
    }

    fun degreesToSurfaceRotation(degrees: Int): Int =
        when (normalizeQuarterTurnDegrees(degrees)) {
          90 -> Surface.ROTATION_90
          180 -> Surface.ROTATION_180
          270 -> Surface.ROTATION_270
          else -> Surface.ROTATION_0
        }

    fun surfaceRotationToDegrees(surfaceRotation: Int): Int =
        when (surfaceRotation) {
          Surface.ROTATION_90 -> 90
          Surface.ROTATION_180 -> 180
          Surface.ROTATION_270 -> 270
          else -> 0
        }

    private fun resolveDefaultDisplayRotation(context: Context): Int {
      val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
      return displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
    }

    @Volatile private var instance: CameraSessionManager? = null

    fun getInstance(context: Context): CameraSessionManager =
        instance
            ?: synchronized(this) {
              instance
                  ?: run {
                    val appCtx = context.applicationContext ?: context
                    val ioExecutor: Executor = Executors.newSingleThreadExecutor()
                    CameraSessionManager(
                            appContext = appCtx,
                            backend = AndroidCameraXSessionBackend(appCtx, ioExecutor),
                        )
                        .also { instance = it }
                  }
            }
  }
}
