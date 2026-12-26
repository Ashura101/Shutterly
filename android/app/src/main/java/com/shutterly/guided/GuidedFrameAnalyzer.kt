package com.shutterly.guided

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.shutterly.camera.CameraAnalysisFrame
import com.shutterly.media.NormalizedLandmark
import com.shutterly.media.NormalizedRect
import kotlin.math.max

/** Tunables for live guided frame analysis on the camera analyzer executor. */
data class GuidedFrameAnalyzerConfig(
    val pose: GuidedPoseConfig = GuidedPoseConfig(),
    val faceDetectionEnabled: Boolean = true,
    /** Face detection is much cheaper than pose, but still capped to avoid competing for frames. */
    val faceDetectionIntervalMs: Long = DEFAULT_FACE_DETECTION_INTERVAL_MS,
    /** Mirror front-lens landmarks so UI overlays and matching share the displayed orientation. */
    val mirrorFrontCameraLandmarks: Boolean = true,
) {
  companion object {
    const val DEFAULT_FACE_DETECTION_INTERVAL_MS = 1_000L
  }
}

/** Normalized, display-oriented observation for one analyzed camera frame. */
data class GuidedFrameObservation(
    val frameTimestampMs: Long,
    val landmarks: List<NormalizedLandmark>,
    val bodyBounds: NormalizedRect?,
    val faceBounds: NormalizedRect?,
    val personMask: PersonMaskSummary?,
    val confidence: Float,
    val frameWidth: Int,
    val frameHeight: Int,
    val rotationDegrees: Int,
    val mirrored: Boolean,
)

/** Result sink for [GuidedFrameAnalyzer]; failures never crash the camera pipeline. */
interface GuidedFrameListener {
  fun onFrameAnalyzed(observation: GuidedFrameObservation)

  fun onFrameAnalysisFailed(reason: String)
}

/** Contract over the live guided frame analyzer so session coordination is JVM-testable. */
interface GuidedFrameStreamAnalyzer : AutoCloseable {
  fun start()

  val isReady: Boolean

  fun analyze(frame: CameraAnalysisFrame, listener: GuidedFrameListener)
}

/**
 * Runs MediaPipe Pose Landmarker (+ optional pose segmentation) and ML Kit face detection over
 * camera analysis frames. Everything stays on-device inside `com.shutterly.guided`; only the compact
 * [GuidedFrameObservation] leaves this class.
 *
 * Frames arrive on the single CameraX analyzer executor. The camera module already drops frames
 * that exceed the target budget, and this class is synchronous so no frame ever queues here.
 */
class GuidedFrameAnalyzer(
    private val context: Context,
    private val config: GuidedFrameAnalyzerConfig = GuidedFrameAnalyzerConfig(),
    private val poseEngineFactory: () -> GuidedPoseEngine = {
      MediaPipePoseEngine.create(context, config.pose, com.google.mediapipe.tasks.vision.core.RunningMode.VIDEO)
    },
    private val faceDetectorFactory: () -> FaceBoundsDetector = { MlKitFaceBoundsDetector() },
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
) : GuidedFrameStreamAnalyzer {

  @Volatile private var poseEngine: GuidedPoseEngine? = null
  @Volatile private var faceDetector: FaceBoundsDetector? = null
  private var lastFaceDetectionAtMs: Long = Long.MIN_VALUE
  private var cachedFaceBounds: NormalizedRect? = null
  private var lastPoseTimestampMs: Long = Long.MIN_VALUE
  private var perfWindowStartMs: Long = Long.MIN_VALUE
  private var perfWindowFrames: Int = 0
  private var perfWindowTotalMs: Long = 0L

  @Volatile private var closed = false

  /** Initializes inference engines. Safe to call repeatedly; inference is loaded lazily. */
  @Synchronized
  override fun start() {
    if (closed) return
    if (poseEngine == null) {
      poseEngine = poseEngineFactory()
    }
    if (config.faceDetectionEnabled && faceDetector == null) {
      faceDetector = faceDetectorFactory()
    }
  }

  /** True once both required engines are available. */
  override val isReady: Boolean
    get() = !closed && poseEngine != null

  @Synchronized
  override fun analyze(frame: CameraAnalysisFrame, listener: GuidedFrameListener) {
    if (closed) return
    val engine =
        poseEngine
            ?: run {
              listener.onFrameAnalysisFailed("Guided pose engine is not initialized.")
              return
            }

    val source =
        runCatching { frame.imageProxy.toBitmap() }.getOrElse { throwable ->
          listener.onFrameAnalysisFailed(
              "Unable to convert camera frame: ${throwable.message ?: throwable.javaClass.simpleName}",
          )
          return
        }

    val upright = rotateUpright(source, frame.rotationDegrees)
    // Capture dimensions before MediaPipe wraps/closes the bitmap, which may recycle it.
    val frameWidth = upright.width
    val frameHeight = upright.height
    try {
      val nowMs = clockMs()
      val faceBounds = updateFaceBounds(upright, nowMs)
      val timestampMs = max(nowMs, lastPoseTimestampMs + 1L)
      lastPoseTimestampMs = timestampMs

      val detection =
          runCatching { engine.detectVideoFrame(upright, timestampMs) }
              .onFailure { throwable ->
                Log.w(TAG, "Pose inference failed: ${throwable.message}", throwable)
              }
              .getOrNull()

      val orientation =
          FrameOrientation(
              rotationDegrees = 0,
              mirrored = frame.isMirrored && config.mirrorFrontCameraLandmarks,
          )
      val personMask =
          detection?.personMask?.let { mask ->
            PersonMaskSummarizer.summarize(
                width = mask.width,
                height = mask.height,
                channels = mask.channels,
                sample = mask::sample,
            )
          }

      listener.onFrameAnalyzed(
          GuidedObservationComposer.compose(
              frameTimestampMs = frame.frameTimestampMs,
              rawLandmarks = detection?.landmarks.orEmpty(),
              faceBounds = faceBounds,
              personMask = personMask,
              frameWidth = frameWidth,
              frameHeight = frameHeight,
              orientation = orientation,
          ),
      )
      recordPerfSample(nowMs, clockMs() - nowMs)
    } finally {
      if (!upright.isRecycled) upright.recycle()
    }
  }

  private fun updateFaceBounds(upright: Bitmap, nowMs: Long): NormalizedRect? {
    val detector = faceDetector ?: return null
    val elapsed = nowMs - lastFaceDetectionAtMs
    if (elapsed in 0 until config.faceDetectionIntervalMs) {
      return cachedFaceBounds
    }
    lastFaceDetectionAtMs = nowMs
    runCatching { detector.detect(upright) }
        .onSuccess { bounds -> cachedFaceBounds = bounds }
        .onFailure { throwable ->
          Log.w(TAG, "Face detection failed: ${throwable.message}", throwable)
        }
    return cachedFaceBounds
  }

  /** Rotates the sensor buffer clockwise into upright space; recycles the source when copied. */
  private fun rotateUpright(source: Bitmap, rotationDegrees: Int): Bitmap {
    val normalized = GuidedCoordinateMath.normalizeQuarterTurn(rotationDegrees)
    if (normalized == 0) return source
    return runCatching {
          val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
          Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }
        .getOrElse { source }
        .also { rotated -> if (rotated !== source) source.recycle() }
  }

  private fun recordPerfSample(startMs: Long, elapsedMs: Long) {
    if (!Log.isLoggable(TAG, Log.DEBUG)) return
    if (perfWindowStartMs == Long.MIN_VALUE) {
      perfWindowStartMs = startMs
    }
    perfWindowFrames += 1
    perfWindowTotalMs += elapsedMs.coerceAtLeast(0L)
    val windowMs = startMs - perfWindowStartMs
    if (windowMs >= PERF_LOG_INTERVAL_MS) {
      val fps = if (windowMs > 0L) perfWindowFrames * 1000f / windowMs else 0f
      val avgMs = perfWindowTotalMs.toFloat() / perfWindowFrames
      Log.d(TAG, "Guided analysis: %.1f FPS (avg %.1f ms, %d frames)".format(fps, avgMs, perfWindowFrames))
      perfWindowStartMs = startMs
      perfWindowFrames = 0
      perfWindowTotalMs = 0L
    }
  }

  @Synchronized
  override fun close() {
    closed = true
    runCatching { poseEngine?.close() }
    runCatching { faceDetector?.close() }
    poseEngine = null
    faceDetector = null
  }

  companion object {
    private const val TAG = "GuidedFrameAnalyzer"
    private const val PERF_LOG_INTERVAL_MS = 2_000L
  }
}
