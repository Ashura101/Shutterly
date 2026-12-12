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

/**
 * Fabric preview container hosting a CameraX [PreviewView] wired to [CameraSessionManager] while
 * retaining an optional status overlay label.
 */
class ShutterlyCameraPreviewView(
    context: Context,
    private val sessionManager: CameraSessionManager? = null,
) : FrameLayout(context) {

  private val previewView =
      PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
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

  var previewResizeMode: String = DEFAULT_RESIZE_MODE
    private set

  var currentOverlayLabel: String? = null
    private set

  init {
    setBackgroundColor(Color.parseColor("#0B0D10"))
    addView(
        previewView,
        LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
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
  }

  override fun onDetachedFromWindow() {
    sessionManager?.detachPreviewSurface(previewView.surfaceProvider)
    super.onDetachedFromWindow()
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
    if (active) {
      sessionManager?.attachPreviewSurface(previewView.surfaceProvider)
    }
    updateAccessibilityDescription()
  }

  fun setPreviewResizeMode(mode: String?) {
    previewResizeMode =
        when (mode) {
          "contain" -> "contain"
          else -> DEFAULT_RESIZE_MODE
        }
    previewView.scaleType =
        if (previewResizeMode == "contain") {
          PreviewView.ScaleType.FIT_CENTER
        } else {
          PreviewView.ScaleType.FILL_CENTER
        }
  }

  private fun updateAccessibilityDescription() {
    val stateText = if (isPreviewActive) "active" else "standby"
    val labelPart = currentOverlayLabel?.let { ", $it" }.orEmpty()
    contentDescription = "Shutterly camera preview container ($stateText$labelPart)"
  }

  companion object {
    const val DEFAULT_RESIZE_MODE = "cover"
  }
}
