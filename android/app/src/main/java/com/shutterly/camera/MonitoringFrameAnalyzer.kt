package com.shutterly.camera

import android.graphics.ImageFormat
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Pure YUV math helpers for histogram normalization, focus peaking thresholds, and zebra warnings. */
internal object YuvMonitoringMath {
  const val BIN_COUNT = HistogramUpdatedEvent.BIN_COUNT
  const val DEFAULT_MAX_SAMPLE_DIM = 320
  const val ZEBRA_LIGHT_ARGB = 0xD9FFFFFF.toInt()
  const val ZEBRA_DARK_ARGB = 0xA61C1C1E.toInt()

  fun computeSampleStep(
      width: Int,
      height: Int,
      maxSampleDimension: Int = DEFAULT_MAX_SAMPLE_DIM,
  ): Int {
    if (width <= 0 || height <= 0 || maxSampleDimension <= 0) return 1
    val largest = max(width, height)
    return max(1, largest / maxSampleDimension)
  }

  /**
   * Normalizes integer histogram counts to `[0.0, 1.0]` relative to the peak bin so UI charts scale
   * predictably across dark and bright scenes.
   */
  fun normalizeHistogramBins(counts: IntArray, peakCount: Int): List<Double> {
    if (counts.size != BIN_COUNT || peakCount <= 0) {
      return List(BIN_COUNT) { 0.0 }
    }
    val invPeak = 1.0 / peakCount.toDouble()
    return List(BIN_COUNT) { idx -> (counts[idx] * invPeak).coerceIn(0.0, 1.0) }
  }

  /**
   * Maps normalized sensitivity `[0.1..1.0]` to an edge gradient threshold `[30..165]` on 4-neighbor
   * luminance differences `|R - L| + |D - U|` (range `0..510`).
   */
  fun peakingThresholdFromSensitivity(sensitivity: Float): Int {
    val clamped = MonitoringConfig.clampPeakingSensitivity(sensitivity)
    return ((1.0f - clamped) * 150.0f + 30.0f).roundToInt().coerceIn(20, 220)
  }

  /** Maps normalized highlight threshold `[0.70..1.0]` to an 8-bit luma cutoff `[179..255]`. */
  fun zebraByteThreshold(thresholdNormalized: Float): Int {
    val clamped = MonitoringConfig.clampZebraThreshold(thresholdNormalized)
    return (clamped * 255.0f).roundToInt().coerceIn(0, 255)
  }

  /** Diagonal 45-degree zebra stripe ARGB color at sampled coordinates `(sx, sy)`. */
  fun zebraStripeColor(sx: Int, sy: Int): Int =
      if (((sx + sy) and 3) < 2) ZEBRA_LIGHT_ARGB else ZEBRA_DARK_ARGB

  /** Full-range BT.601 YCbCr -> RGB conversion returning packed RGB channels in `[0..255]`. */
  inline fun yuvToRgb(y: Int, u: Int, v: Int, onRgb: (r: Int, g: Int, b: Int) -> Unit) {
    val d = u - 128
    val e = v - 128
    val r = (y + ((359 * e) shr 8)).coerceIn(0, 255)
    val g = (y - ((88 * d + 183 * e) shr 8)).coerceIn(0, 255)
    val b = (y + ((454 * d) shr 8)).coerceIn(0, 255)
    onRgb(r, g, b)
  }
}

/**
 * Reusable single-thread YUV_420_888 analyzer computing 64-bin luminance/RGB histograms and
 * native Focus Peaking + Zebra exposure warning overlay buffers without per-frame allocations.
 */
internal class MonitoringFrameProcessor(
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val maxSampleDimension: Int = YuvMonitoringMath.DEFAULT_MAX_SAMPLE_DIM,
) {
  data class ProcessedFrame(
      val histogramEvent: HistogramUpdatedEvent?,
      val overlayFrame: MonitoringOverlayFrame?,
      val clearOverlay: Boolean,
  )

  private val lumaBins = IntArray(YuvMonitoringMath.BIN_COUNT)
  private val redBins = IntArray(YuvMonitoringMath.BIN_COUNT)
  private val greenBins = IntArray(YuvMonitoringMath.BIN_COUNT)
  private val blueBins = IntArray(YuvMonitoringMath.BIN_COUNT)
  private var lumaGrid = IntArray(0)
  private var overlayPixels = IntArray(0)

  fun processImageProxy(
      imageProxy: ImageProxy,
      cameraId: String,
      config: MonitoringConfig,
      isFixedFocus: Boolean,
      isMirrored: Boolean,
  ): ProcessedFrame {
    try {
      if (imageProxy.format != ImageFormat.YUV_420_888 || imageProxy.planes.size < 3) {
        return ProcessedFrame(histogramEvent = null, overlayFrame = null, clearOverlay = false)
      }
      val yPlane = imageProxy.planes[0]
      val uPlane = imageProxy.planes[1]
      val vPlane = imageProxy.planes[2]
      return processYuvPlanes(
          width = imageProxy.width,
          height = imageProxy.height,
          rotationDegrees = imageProxy.imageInfo.rotationDegrees,
          yBuffer = yPlane.buffer,
          yRowStride = yPlane.rowStride,
          yPixelStride = yPlane.pixelStride,
          uBuffer = uPlane.buffer,
          vBuffer = vPlane.buffer,
          uvRowStride = uPlane.rowStride,
          uvPixelStride = uPlane.pixelStride,
          vRowStride = vPlane.rowStride,
          vPixelStride = vPlane.pixelStride,
          cameraId = cameraId,
          config = config,
          isFixedFocus = isFixedFocus,
          isMirrored = isMirrored,
      )
    } finally {
      imageProxy.close()
    }
  }

  fun processYuvPlanes(
      width: Int,
      height: Int,
      rotationDegrees: Int,
      yBuffer: ByteBuffer,
      yRowStride: Int,
      yPixelStride: Int,
      uBuffer: ByteBuffer?,
      vBuffer: ByteBuffer?,
      uvRowStride: Int,
      uvPixelStride: Int,
      vRowStride: Int = uvRowStride,
      vPixelStride: Int = uvPixelStride,
      cameraId: String,
      config: MonitoringConfig,
      isFixedFocus: Boolean,
      isMirrored: Boolean,
  ): ProcessedFrame {
    if (width <= 0 || height <= 0 || !config.requiresImageAnalysis) {
      return ProcessedFrame(
          histogramEvent = null,
          overlayFrame = null,
          clearOverlay = !config.requiresOverlayOutput,
      )
    }

    val step = YuvMonitoringMath.computeSampleStep(width, height, maxSampleDimension)
    val sampleW = (width + step - 1) / step
    val sampleH = (height + step - 1) / step
    val sampleTotal = sampleW * sampleH
    if (sampleW <= 0 || sampleH <= 0 || sampleTotal <= 0) {
      return ProcessedFrame(histogramEvent = null, overlayFrame = null, clearOverlay = true)
    }

    val computeHistogram = config.histogramEnabled
    val computeRgb = computeHistogram && config.rgbHistogramEnabled && uBuffer != null && vBuffer != null
    val computePeaking = config.focusPeakingEnabled && !isFixedFocus && sampleW >= 3 && sampleH >= 3
    val computeZebra = config.zebraEnabled
    val computeOverlay = computePeaking || computeZebra

    if (computeHistogram) {
      lumaBins.fill(0)
      if (computeRgb) {
        redBins.fill(0)
        greenBins.fill(0)
        blueBins.fill(0)
      }
    }
    if (computePeaking && lumaGrid.size < sampleTotal) {
      lumaGrid = IntArray(sampleTotal)
    }
    if (computeOverlay) {
      if (overlayPixels.size < sampleTotal) {
        overlayPixels = IntArray(sampleTotal)
      }
      overlayPixels.fill(0, 0, sampleTotal)
    }

    val zebraCutoff = YuvMonitoringMath.zebraByteThreshold(config.zebraThreshold)
    val peakingThreshold = YuvMonitoringMath.peakingThresholdFromSensitivity(config.focusPeakingSensitivity)
    val peakingColor = config.focusPeakingColor.argbColor

    val yLimit = yBuffer.limit()
    val uLimit = uBuffer?.limit() ?: 0
    val vLimit = vBuffer?.limit() ?: 0

    var lumaSum = 0L
    var shadowClipCount = 0
    var highlightClipCount = 0
    var sampledCount = 0

    var sy = 0
    var yCoord = 0
    while (sy < sampleH && yCoord < height) {
      val yRowOffset = yCoord * yRowStride
      val uvY = yCoord shr 1
      val uRowOffset = uvY * uvRowStride
      val vRowOffset = uvY * vRowStride
      val gridRowOffset = sy * sampleW

      var sx = 0
      var xCoord = 0
      while (sx < sampleW && xCoord < width) {
        val yPos = yRowOffset + xCoord * yPixelStride
        val luma = if (yPos in 0 until yLimit) (yBuffer.get(yPos).toInt() and 0xFF) else 0
        val idx = gridRowOffset + sx

        if (computePeaking) {
          lumaGrid[idx] = luma
        }

        if (computeHistogram) {
          sampledCount += 1
          lumaSum += luma
          val bin = (luma shr 2).coerceIn(0, YuvMonitoringMath.BIN_COUNT - 1)
          lumaBins[bin] += 1
          if (luma <= 3) shadowClipCount += 1
          if (luma >= zebraCutoff) highlightClipCount += 1

          if (computeRgb) {
            val uvX = xCoord shr 1
            val uPos = uRowOffset + uvX * uvPixelStride
            val vPos = vRowOffset + uvX * vPixelStride
            val uVal = if (uPos in 0 until uLimit) (uBuffer.get(uPos).toInt() and 0xFF) else 128
            val vVal = if (vPos in 0 until vLimit) (vBuffer.get(vPos).toInt() and 0xFF) else 128
            YuvMonitoringMath.yuvToRgb(luma, uVal, vVal) { r, g, b ->
              redBins[(r shr 2).coerceIn(0, YuvMonitoringMath.BIN_COUNT - 1)] += 1
              greenBins[(g shr 2).coerceIn(0, YuvMonitoringMath.BIN_COUNT - 1)] += 1
              blueBins[(b shr 2).coerceIn(0, YuvMonitoringMath.BIN_COUNT - 1)] += 1
            }
          }
        }

        if (computeZebra && luma >= zebraCutoff) {
          overlayPixels[idx] = YuvMonitoringMath.zebraStripeColor(sx, sy)
        }

        sx += 1
        xCoord += step
      }
      sy += 1
      yCoord += step
    }

    if (computePeaking) {
      var gy = 1
      while (gy < sampleH - 1) {
        val rowOffset = gy * sampleW
        var gx = 1
        while (gx < sampleW - 1) {
          val idx = rowOffset + gx
          val gradX = abs(lumaGrid[idx + 1] - lumaGrid[idx - 1])
          val gradY = abs(lumaGrid[idx + sampleW] - lumaGrid[idx - sampleW])
          if (gradX + gradY >= peakingThreshold) {
            overlayPixels[idx] = peakingColor
          }
          gx += 1
        }
        gy += 1
      }
    }

    val histogramEvent =
        if (computeHistogram && sampledCount > 0) {
          var peakLuma = 0
          for (count in lumaBins) {
            if (count > peakLuma) peakLuma = count
          }
          var redNormalized: List<Double>? = null
          var greenNormalized: List<Double>? = null
          var blueNormalized: List<Double>? = null
          if (computeRgb) {
            var peakRgb = 0
            for (i in 0 until YuvMonitoringMath.BIN_COUNT) {
              if (redBins[i] > peakRgb) peakRgb = redBins[i]
              if (greenBins[i] > peakRgb) peakRgb = greenBins[i]
              if (blueBins[i] > peakRgb) peakRgb = blueBins[i]
            }
            redNormalized = YuvMonitoringMath.normalizeHistogramBins(redBins, peakRgb)
            greenNormalized = YuvMonitoringMath.normalizeHistogramBins(greenBins, peakRgb)
            blueNormalized = YuvMonitoringMath.normalizeHistogramBins(blueBins, peakRgb)
          }

          HistogramUpdatedEvent(
              cameraId = cameraId,
              bins = YuvMonitoringMath.normalizeHistogramBins(lumaBins, peakLuma),
              redBins = redNormalized,
              greenBins = greenNormalized,
              blueBins = blueNormalized,
              meanLuminance = (lumaSum.toDouble() / (sampledCount * 255.0)).coerceIn(0.0, 1.0),
              shadowClippingRatio =
                  (shadowClipCount.toDouble() / sampledCount.toDouble()).coerceIn(0.0, 1.0),
              highlightClippingRatio =
                  (highlightClipCount.toDouble() / sampledCount.toDouble()).coerceIn(0.0, 1.0),
              sampleCount = sampledCount,
              timestampMs = clockMs(),
          )
        } else {
          null
        }

    val overlayFrame =
        if (computeOverlay) {
          MonitoringOverlayFrame(
              width = sampleW,
              height = sampleH,
              argbPixels = overlayPixels.copyOf(sampleTotal),
              rotationDegrees = rotationDegrees,
              isMirrored = isMirrored,
          )
        } else {
          null
        }

    return ProcessedFrame(
        histogramEvent = histogramEvent,
        overlayFrame = overlayFrame,
        clearOverlay = !computeOverlay,
    )
  }
}
