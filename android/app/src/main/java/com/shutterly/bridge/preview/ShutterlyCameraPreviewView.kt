package com.shutterly.bridge.preview

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.camera.view.PreviewView
import com.shutterly.camera.CameraSessionManager
import com.shutterly.camera.PreviewMeteringPointSource

/**
 * Fabric preview container hosting a CameraX [PreviewView] wired to [CameraSessionManager] while
 * retaining an optional status overlay label. Defaults to [PreviewView.ImplementationMode.PERFORMANCE]
 * for low-latency full-screen viewfinder rendering, while supporting `compatible` when clipped or
 * transformed.
 */
class ShutterlyCameraPreviewView(
    context: Context,
    private val sessionManager: CameraSessionManager? = null,
) : FrameLayout(context) {

  private val previewView =
      PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        scaleType = PreviewView.ScaleType.FILL_CENTER
        visibility = View.GONE
      }

  private val monitoringOverlayView =
      MonitoringOverlayView(context).apply {
        visibility = View.GONE
      }

  private val statusLabel =
      TextView(context).apply {
        setTextColor(Color.parseColor("#E5E7EB"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        gravity = Gravity.CENTER
        val paddingPx =
            TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    16f,
                    resources.displayMetrics,
                )
                .toInt()
        setPadding(paddingPx, paddingPx, paddingPx, paddingPx)
        visibility = View.GONE
      }

  private val measureAndLayout = Runnable {
    measure(
        MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
    )
    layout(left, top, right, bottom)
  }

  var isPreviewActive: Boolean = false
    private set

  var previewResizeMode: String = PreviewLayoutMapper.RESIZE_COVER
    private set

  var previewImplementationMode: String = PreviewLayoutMapper.MODE_PERFORMANCE
    private set

  var previewAspectRatio: String = PreviewLayoutMapper.ASPECT_FULL
    private set

  var currentOverlayLabel: String? = null
    private set

  private val meteringPointSource = PreviewMeteringPointSource { normalizedX, normalizedY ->
    val w = previewView.width
    val h = previewView.height
    if (w <= 0 || h <= 0 || !normalizedX.isFinite() || !normalizedY.isFinite()) {
      null
    } else {
      val px = normalizedX.coerceIn(0f, 1f) * w.toFloat()
      val py = normalizedY.coerceIn(0f, 1f) * h.toFloat()
      previewView.meteringPointFactory.createPoint(px, py)
    }
  }

  init {
    setBackgroundColor(Color.parseColor("#0B0D10"))
    addView(
        previewView,
        LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER),
    )
    addView(
        monitoringOverlayView,
        LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER),
    )
    addView(
        statusLabel,
        LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER),
    )
    updateAccessibilityDescription()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    sessionManager?.attachPreviewSurface(previewView.surfaceProvider)
    sessionManager?.attachMeteringPointSource(meteringPointSource)
    sessionManager?.attachMonitoringOverlaySink(monitoringOverlayView)
  }

  override fun onDetachedFromWindow() {
    sessionManager?.detachMonitoringOverlaySink(monitoringOverlayView)
    sessionManager?.detachMeteringPointSource(meteringPointSource)
    sessionManager?.detachPreviewSurface(previewView.surfaceProvider)
    monitoringOverlayView.clear()
    super.onDetachedFromWindow()
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    applyPreviewFrameSize(w, h)
  }

  override fun requestLayout() {
    super.requestLayout()
    post(measureAndLayout)
  }

  fun setOverlayLabel(label: String?) {
    val normalized = label?.trim()?.takeIf(String::isNotEmpty)
    currentOverlayLabel = normalized
    if (normalized != null) {
      statusLabel.text = normalized
      statusLabel.visibility = View.VISIBLE
    } else {
      statusLabel.text = ""
      statusLabel.visibility = View.GONE
    }
    updateAccessibilityDescription()
  }

  fun setPreviewActive(active: Boolean) {
    isPreviewActive = active
    previewView.visibility = if (active) View.VISIBLE else View.GONE
    monitoringOverlayView.visibility = if (active) View.VISIBLE else View.GONE
    if (active) {
      sessionManager?.attachPreviewSurface(previewView.surfaceProvider)
      sessionManager?.attachMeteringPointSource(meteringPointSource)
      sessionManager?.attachMonitoringOverlaySink(monitoringOverlayView)
    } else {
      monitoringOverlayView.clear()
    }
    updateAccessibilityDescription()
  }

  fun setPreviewResizeMode(mode: String?) {
    previewResizeMode = PreviewLayoutMapper.normalizeResizeMode(mode)
    previewView.scaleType = PreviewLayoutMapper.toPreviewScaleType(previewResizeMode)
    monitoringOverlayView.setResizeMode(previewResizeMode)
  }

  fun setImplementationMode(mode: String?) {
    val normalized = PreviewLayoutMapper.normalizeImplementationMode(mode)
    if (normalized == previewImplementationMode) {
      return
    }
    previewImplementationMode = normalized
    previewView.implementationMode = PreviewLayoutMapper.toPreviewImplementationMode(normalized)
    if (isPreviewActive) {
      sessionManager?.attachPreviewSurface(previewView.surfaceProvider)
    }
  }

  fun setPreviewAspectRatio(aspectRatio: String?) {
    val normalized = PreviewLayoutMapper.normalizeAspectRatio(aspectRatio)
    if (normalized == previewAspectRatio) {
      return
    }
    previewAspectRatio = normalized
    applyPreviewFrameSize(width, height)
  }

  private fun applyPreviewFrameSize(containerWidth: Int, containerHeight: Int) {
    val frameSize =
        PreviewLayoutMapper.computePreviewFrameSize(
            containerWidth = containerWidth,
            containerHeight = containerHeight,
            aspectRatio = previewAspectRatio,
        )
    val currentParams = previewView.layoutParams as? LayoutParams ?: return
    if (currentParams.width != frameSize.width ||
        currentParams.height != frameSize.height ||
        currentParams.gravity != Gravity.CENTER) {
      previewView.layoutParams = LayoutParams(frameSize.width, frameSize.height, Gravity.CENTER)
      monitoringOverlayView.layoutParams =
          LayoutParams(frameSize.width, frameSize.height, Gravity.CENTER)
      requestLayout()
    }
  }

  private fun updateAccessibilityDescription() {
    val stateText = if (isPreviewActive) "active" else "standby"
    val labelPart = currentOverlayLabel?.let { ", $it" }.orEmpty()
    contentDescription = "Shutterly camera preview container ($stateText$labelPart)"
  }

  companion object {
    const val DEFAULT_RESIZE_MODE = PreviewLayoutMapper.RESIZE_COVER
  }
}
