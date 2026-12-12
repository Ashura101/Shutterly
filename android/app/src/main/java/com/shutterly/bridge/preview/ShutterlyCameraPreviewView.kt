package com.shutterly.bridge.preview

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Minimal Fabric preview container used in Phase B to validate native view mounting and prop
 * updates before camera hardware binding in Phase C.
 */
class ShutterlyCameraPreviewView(context: Context) : FrameLayout(context) {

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

  var isPreviewActive: Boolean = false
    private set

  var previewResizeMode: String = DEFAULT_RESIZE_MODE
    private set

  var currentOverlayLabel: String? = null
    private set

  init {
    setBackgroundColor(Color.parseColor("#0B0D10"))
    addView(
        statusLabel,
        LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER),
    )
    updateAccessibilityDescription()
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
    updateAccessibilityDescription()
  }

  fun setPreviewResizeMode(mode: String?) {
    previewResizeMode =
        when (mode) {
          "contain" -> "contain"
          else -> DEFAULT_RESIZE_MODE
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
