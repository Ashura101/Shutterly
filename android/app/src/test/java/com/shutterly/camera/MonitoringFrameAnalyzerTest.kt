package com.shutterly.camera

import android.graphics.ImageFormat
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitoringFrameAnalyzerTest {

  @Test
  fun `normalizeHistogramBins scales by peak count and handles empty input`() {
    val empty = YuvMonitoringMath.normalizeHistogramBins(IntArray(64), 0)
    assertEquals(64, empty.size)
    assertTrue(empty.all { it == 0.0 })

    val counts = IntArray(64)
    counts[0] = 25
    counts[31] = 100
    counts[63] = 50
    val normalized = YuvMonitoringMath.normalizeHistogramBins(counts, 100)
    assertEquals(64, normalized.size)
    assertEquals(0.25, normalized[0], 1e-6)
    assertEquals(1.0, normalized[31], 1e-6)
    assertEquals(0.5, normalized[63], 1e-6)
    assertEquals(0.0, normalized[10], 1e-6)
  }

  @Test
  fun `peaking and zebra threshold math clamps cleanly`() {
    val highSens = YuvMonitoringMath.peakingThresholdFromSensitivity(1.0f)
    val midSens = YuvMonitoringMath.peakingThresholdFromSensitivity(0.5f)
    val lowSens = YuvMonitoringMath.peakingThresholdFromSensitivity(0.1f)
    assertTrue(highSens < midSens)
    assertTrue(midSens < lowSens)

    assertEquals(255, YuvMonitoringMath.zebraByteThreshold(1.5f))
    assertEquals(179, YuvMonitoringMath.zebraByteThreshold(0.2f))
    assertEquals(242, YuvMonitoringMath.zebraByteThreshold(0.95f))

    assertEquals(4, FocusPeakingColor.values().size.coerceAtMost(4))
    assertEquals(FocusPeakingColor.CYAN, FocusPeakingColor.fromString(" cyan "))
  }

  @Test
  fun `computes luminance and optional RGB histograms with clipping stats and stride padding`() {
    val width = 8
    val height = 8
    val yRowStride = 12 // padded row stride > width
    val yBytes = ByteArray(yRowStride * height)
    val uBytes = ByteArray((width / 2) * (height / 2)) { 128.toByte() }
    val vBytes = ByteArray((width / 2) * (height / 2)) { 128.toByte() }

    // Top half dark (luma=2 -> bin 0, shadow clipped), bottom half bright (luma=250 -> bin 62, zebra clipped at 95%)
    for (row in 0 until height) {
      val luma = if (row < 4) 2 else 250
      for (col in 0 until width) {
        yBytes[row * yRowStride + col] = luma.toByte()
      }
    }

    val processor = MonitoringFrameProcessor(clockMs = { 4242L }, maxSampleDimension = 320)
    val result =
        processor.processYuvPlanes(
            width = width,
            height = height,
            rotationDegrees = 90,
            yBuffer = ByteBuffer.wrap(yBytes),
            yRowStride = yRowStride,
            yPixelStride = 1,
            uBuffer = ByteBuffer.wrap(uBytes),
            vBuffer = ByteBuffer.wrap(vBytes),
            uvRowStride = width / 2,
            uvPixelStride = 1,
            cameraId = "0",
            config =
                MonitoringConfig(
                    histogramEnabled = true,
                    rgbHistogramEnabled = true,
                    zebraThreshold = 0.95f,
                ),
            isFixedFocus = false,
            isMirrored = false,
        )

    val hist = result.histogramEvent
    assertNotNull(hist)
    requireNotNull(hist)
    assertEquals("0", hist.cameraId)
    assertEquals(64, hist.bins.size)
    assertEquals(1.0, hist.bins[0], 1e-6)
    assertEquals(1.0, hist.bins[62], 1e-6)
    assertEquals(0.0, hist.bins[30], 1e-6)
    assertEquals(0.5, hist.shadowClippingRatio, 1e-6)
    assertEquals(0.5, hist.highlightClippingRatio, 1e-6)
    assertEquals(64, hist.sampleCount)
    assertEquals(4242L, hist.timestampMs)
    assertNotNull(hist.redBins)
    assertNotNull(hist.greenBins)
    assertNotNull(hist.blueBins)
    assertEquals(1.0, hist.redBins!![0], 1e-6)
    assertEquals(1.0, hist.greenBins!![62], 1e-6)
    assertNull(result.overlayFrame)
    assertTrue(result.clearOverlay)
  }

  @Test
  fun `computes focus peaking edges and disables cleanly on fixed-focus lenses`() {
    val width = 10
    val height = 10
    val yBytes = ByteArray(width * height)
    for (row in 0 until height) {
      for (col in 0 until width) {
        // Sharp vertical edge between col=4 (luma=10) and col=5 (luma=220)
        yBytes[row * width + col] = (if (col >= 5) 220 else 10).toByte()
      }
    }

    val processor = MonitoringFrameProcessor(maxSampleDimension = 320)
    val activeResult =
        processor.processYuvPlanes(
            width = width,
            height = height,
            rotationDegrees = 0,
            yBuffer = ByteBuffer.wrap(yBytes),
            yRowStride = width,
            yPixelStride = 1,
            uBuffer = null,
            vBuffer = null,
            uvRowStride = 0,
            uvPixelStride = 1,
            cameraId = "0",
            config =
                MonitoringConfig(
                    focusPeakingEnabled = true,
                    focusPeakingColor = FocusPeakingColor.GREEN,
                    focusPeakingSensitivity = 0.5f,
                ),
            isFixedFocus = false,
            isMirrored = false,
        )

    val overlay = activeResult.overlayFrame
    assertNotNull(overlay)
    requireNotNull(overlay)
    assertEquals(width, overlay.width)
    assertEquals(height, overlay.height)
    assertFalse(activeResult.clearOverlay)
    // Edge pixels at col=4 and col=5 (interior rows 1..8) should be painted GREEN
    assertEquals(FocusPeakingColor.GREEN.argbColor, overlay.argbPixels[2 * width + 4])
    assertEquals(FocusPeakingColor.GREEN.argbColor, overlay.argbPixels[2 * width + 5])
    // Flat region at col=1 should remain transparent (0)
    assertEquals(0, overlay.argbPixels[2 * width + 1])

    val fixedFocusResult =
        processor.processYuvPlanes(
            width = width,
            height = height,
            rotationDegrees = 0,
            yBuffer = ByteBuffer.wrap(yBytes),
            yRowStride = width,
            yPixelStride = 1,
            uBuffer = null,
            vBuffer = null,
            uvRowStride = 0,
            uvPixelStride = 1,
            cameraId = "2",
            config =
                MonitoringConfig(
                    focusPeakingEnabled = true,
                    focusPeakingColor = FocusPeakingColor.GREEN,
                ),
            isFixedFocus = true,
            isMirrored = false,
        )
    assertNull(fixedFocusResult.overlayFrame)
    assertTrue(fixedFocusResult.clearOverlay)
  }

  @Test
  fun `renders zebra diagonal stripes above highlight threshold`() {
    val width = 6
    val height = 6
    val yBytes = ByteArray(width * height) { 120.toByte() }
    // Highlight block at (2, 2) and (3, 2) above 90% threshold (230)
    yBytes[2 * width + 2] = 240.toByte()
    yBytes[2 * width + 3] = 240.toByte()

    val processor = MonitoringFrameProcessor(maxSampleDimension = 320)
    val result =
        processor.processYuvPlanes(
            width = width,
            height = height,
            rotationDegrees = 180,
            yBuffer = ByteBuffer.wrap(yBytes),
            yRowStride = width,
            yPixelStride = 1,
            uBuffer = null,
            vBuffer = null,
            uvRowStride = 0,
            uvPixelStride = 1,
            cameraId = "0",
            config = MonitoringConfig(zebraEnabled = true, zebraThreshold = 0.90f),
            isFixedFocus = true,
            isMirrored = true,
        )

    val overlay = result.overlayFrame
    assertNotNull(overlay)
    requireNotNull(overlay)
    assertEquals(180, overlay.rotationDegrees)
    assertTrue(overlay.isMirrored)
    assertEquals(YuvMonitoringMath.zebraStripeColor(2, 2), overlay.argbPixels[2 * width + 2])
    assertEquals(YuvMonitoringMath.zebraStripeColor(3, 2), overlay.argbPixels[2 * width + 3])
    assertEquals(0, overlay.argbPixels[0])
  }

  @Test
  fun `processImageProxy always closes ImageProxy even for unsupported formats`() {
    val processor = MonitoringFrameProcessor()
    val info = mockk<ImageInfo>()
    every { info.rotationDegrees } returns 0
    val imageProxy = mockk<ImageProxy>(relaxed = true)
    every { imageProxy.format } returns ImageFormat.JPEG
    every { imageProxy.imageInfo } returns info

    val result =
        processor.processImageProxy(
            imageProxy = imageProxy,
            cameraId = "0",
            config = MonitoringConfig(histogramEnabled = true),
            isFixedFocus = false,
            isMirrored = false,
        )

    assertNull(result.histogramEvent)
    verify(exactly = 1) { imageProxy.close() }
  }
}
