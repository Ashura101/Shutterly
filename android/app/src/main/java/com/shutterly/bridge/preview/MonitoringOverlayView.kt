package com.shutterly.bridge.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.view.View
import com.shutterly.camera.MonitoringOverlayFrame
import com.shutterly.camera.MonitoringOverlaySink

/**
 * Lightweight native overlay View rendering computed Focus Peaking and Zebra Exposure Warning
 * buffers directly on top of CameraX [androidx.camera.view.PreviewView] without passing image
 * buffers over the JS bridge.
 */
internal class MonitoringOverlayView(context: Context) : View(context), MonitoringOverlaySink {

  private val bufferLock = Any()
  private var stagingPixels = IntArray(0)
  private var stagingWidth = 0
  private var stagingHeight = 0
  private var stagingRotationDegrees = 0
  private var stagingMirrored = false
  private var hasFrame = false

  private var overlayBitmap: Bitmap? = null
  private val drawMatrix = Matrix()
  private val bitmapPaint =
      Paint(Paint.FILTER_BITMAP_FLAG).apply {
        isAntiAlias = false
      }

  @Volatile private var resizeMode: String = PreviewLayoutMapper.RESIZE_COVER

  init {
    setWillNotDraw(false)
    isClickable = false
    isFocusable = false
    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
  }

  fun setResizeMode(mode: String?) {
    val normalized = PreviewLayoutMapper.normalizeResizeMode(mode)
    if (normalized != resizeMode) {
      resizeMode = normalized
      postInvalidate()
    }
  }

  override fun onOverlayFrame(frame: MonitoringOverlayFrame) {
    val pixelCount = frame.width * frame.height
    if (frame.width <= 0 || frame.height <= 0 || pixelCount <= 0 || frame.argbPixels.size < pixelCount) {
      return
    }
    synchronized(bufferLock) {
      if (stagingPixels.size < pixelCount) {
        stagingPixels = IntArray(pixelCount)
      }
      System.arraycopy(frame.argbPixels, 0, stagingPixels, 0, pixelCount)
      stagingWidth = frame.width
      stagingHeight = frame.height
      stagingRotationDegrees = frame.rotationDegrees
      stagingMirrored = frame.isMirrored
      hasFrame = true
    }
    postInvalidate()
  }

  override fun clear() {
    val hadFrame: Boolean
    synchronized(bufferLock) {
      hadFrame = hasFrame
      hasFrame = false
      stagingWidth = 0
      stagingHeight = 0
    }
    if (hadFrame) {
      postInvalidate()
    }
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val w = width
    val h = height
    if (w <= 0 || h <= 0) return

    val frameW: Int
    val frameH: Int
    val rot: Int
    val mirrored: Boolean
    val bitmapToDraw: Bitmap

    synchronized(bufferLock) {
      if (!hasFrame || stagingWidth <= 0 || stagingHeight <= 0) {
        return
      }
      frameW = stagingWidth
      frameH = stagingHeight
      rot = stagingRotationDegrees
      mirrored = stagingMirrored

      var bmp = overlayBitmap
      if (bmp == null || bmp.isRecycled || bmp.width != frameW || bmp.height != frameH) {
        bmp?.recycle()
        bmp = Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888)
        overlayBitmap = bmp
      }
      bmp.setPixels(stagingPixels, 0, frameW, 0, 0, frameW, frameH)
      bitmapToDraw = bmp
    }

    val transform =
        PreviewLayoutMapper.computeOverlayDrawTransform(
            sourceWidth = frameW,
            sourceHeight = frameH,
            viewWidth = w,
            viewHeight = h,
            rotationDegrees = rot,
            isMirrored = mirrored,
            resizeMode = resizeMode,
        ) ?: return

    transform.applyTo(drawMatrix)
    canvas.save()
    canvas.clipRect(0, 0, w, h)
    canvas.drawBitmap(bitmapToDraw, drawMatrix, bitmapPaint)
    canvas.restore()
  }

  override fun onDetachedFromWindow() {
    synchronized(bufferLock) {
      hasFrame = false
      stagingWidth = 0
      stagingHeight = 0
      overlayBitmap?.recycle()
      overlayBitmap = null
    }
    super.onDetachedFromWindow()
  }
}
