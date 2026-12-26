package com.shutterly.guided

import android.content.Context
import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.shutterly.camera.CameraAnalysisFrame
import com.shutterly.media.NormalizedRect
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class GuidedFrameAnalyzerTest {

  private fun mockFrame(bitmap: Bitmap, timestampMs: Long): CameraAnalysisFrame {
    val imageProxy = mockk<ImageProxy>(relaxed = true)
    every { imageProxy.toBitmap() } returns bitmap
    return CameraAnalysisFrame(
        imageProxy = imageProxy,
        cameraId = "0",
        lensFacing = "back",
        rotationDegrees = 0,
        isMirrored = false,
        frameTimestampMs = timestampMs,
    )
  }

  @Test
  fun capturesFrameDimensionsBeforePoseEngineRecyclesBitmap() {
    val context = mockk<Context>(relaxed = true)
    var recycled = false
    val bitmap = mockk<Bitmap>(relaxed = true)
    every { bitmap.width } answers { if (recycled) 0 else 480 }
    every { bitmap.height } answers { if (recycled) 0 else 640 }
    every { bitmap.isRecycled } answers { recycled }
    every { bitmap.recycle() } answers { recycled = true }

    val poseEngine = mockk<GuidedPoseEngine>(relaxed = true)
    every { poseEngine.detectVideoFrame(bitmap, any()) } answers {
      // Simulate MediaPipe MPImage.close() recycling the wrapped Bitmap.
      recycled = true
      null
    }

    val analyzer =
        GuidedFrameAnalyzer(
            context = context,
            config = GuidedFrameAnalyzerConfig(faceDetectionEnabled = false),
            poseEngineFactory = { poseEngine },
            clockMs = { 100L },
        )
    analyzer.start()

    var captured: GuidedFrameObservation? = null
    analyzer.analyze(
        mockFrame(bitmap, timestampMs = 100L),
        object : GuidedFrameListener {
          override fun onFrameAnalyzed(observation: GuidedFrameObservation) {
            captured = observation
          }

          override fun onFrameAnalysisFailed(reason: String) {
            throw AssertionError("Unexpected failure: $reason")
          }
        },
    )

    assertNotNull(captured)
    assertEquals(480, captured?.frameWidth)
    assertEquals(640, captured?.frameHeight)
    analyzer.close()
  }

  @Test
  fun throttlesFaceDetectionUsingDefaultOneSecondInterval() {
    assertEquals(1_000L, GuidedFrameAnalyzerConfig.DEFAULT_FACE_DETECTION_INTERVAL_MS)

    val context = mockk<Context>(relaxed = true)
    var nowMs = 0L
    val bitmap = mockk<Bitmap>(relaxed = true)
    every { bitmap.width } returns 480
    every { bitmap.height } returns 640
    every { bitmap.isRecycled } returns false

    val poseEngine = mockk<GuidedPoseEngine>(relaxed = true)
    every { poseEngine.detectVideoFrame(any(), any()) } returns null

    val faceDetector = mockk<FaceBoundsDetector>(relaxed = true)
    every { faceDetector.detect(any()) } returns NormalizedRect(0.2f, 0.2f, 0.5f, 0.5f)

    val analyzer =
        GuidedFrameAnalyzer(
            context = context,
            config = GuidedFrameAnalyzerConfig(faceDetectionEnabled = true),
            poseEngineFactory = { poseEngine },
            faceDetectorFactory = { faceDetector },
            clockMs = { nowMs },
        )
    analyzer.start()

    val listener =
        object : GuidedFrameListener {
          override fun onFrameAnalyzed(observation: GuidedFrameObservation) = Unit

          override fun onFrameAnalysisFailed(reason: String) = Unit
        }

    // t=0ms runs face detection; t=500ms and t=999ms reuse cache; t=1000ms runs again.
    nowMs = 0L
    analyzer.analyze(mockFrame(bitmap, 0L), listener)
    nowMs = 500L
    analyzer.analyze(mockFrame(bitmap, 500L), listener)
    nowMs = 999L
    analyzer.analyze(mockFrame(bitmap, 999L), listener)
    nowMs = 1_000L
    analyzer.analyze(mockFrame(bitmap, 1_000L), listener)

    verify(exactly = 2) { faceDetector.detect(bitmap) }
    analyzer.close()
  }
}
