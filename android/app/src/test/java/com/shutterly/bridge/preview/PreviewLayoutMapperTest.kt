package com.shutterly.bridge.preview

import android.view.ViewGroup
import androidx.camera.view.PreviewView
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewLayoutMapperTest {

  @Test
  fun `maps implementation mode with PERFORMANCE default and COMPATIBLE option`() {
    assertEquals(
        PreviewView.ImplementationMode.PERFORMANCE,
        PreviewLayoutMapper.toPreviewImplementationMode(null),
    )
    assertEquals(
        PreviewView.ImplementationMode.PERFORMANCE,
        PreviewLayoutMapper.toPreviewImplementationMode("performance"),
    )
    assertEquals(
        PreviewView.ImplementationMode.COMPATIBLE,
        PreviewLayoutMapper.toPreviewImplementationMode("compatible"),
    )
    assertEquals(
        PreviewView.ImplementationMode.COMPATIBLE,
        PreviewLayoutMapper.toPreviewImplementationMode(" COMPATIBLE "),
    )
  }

  @Test
  fun `maps resize mode to PreviewView ScaleType`() {
    assertEquals(PreviewView.ScaleType.FILL_CENTER, PreviewLayoutMapper.toPreviewScaleType(null))
    assertEquals(PreviewView.ScaleType.FILL_CENTER, PreviewLayoutMapper.toPreviewScaleType("cover"))
    assertEquals(
        PreviewView.ScaleType.FIT_CENTER,
        PreviewLayoutMapper.toPreviewScaleType("contain"),
    )
  }

  @Test
  fun `computes orientation-aware frame bounds for 4-3, 16-9, 1-1, and full`() {
    assertEquals(
        PreviewFrameSize(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ),
        PreviewLayoutMapper.computePreviewFrameSize(1080, 2340, "full"),
    )

    // Portrait 1080x2340
    assertEquals(
        PreviewFrameSize(1080, 1440),
        PreviewLayoutMapper.computePreviewFrameSize(1080, 2340, "4:3"),
    )
    assertEquals(
        PreviewFrameSize(1080, 1920),
        PreviewLayoutMapper.computePreviewFrameSize(1080, 2340, "16:9"),
    )
    assertEquals(
        PreviewFrameSize(1080, 1080),
        PreviewLayoutMapper.computePreviewFrameSize(1080, 2340, "1:1"),
    )

    // Landscape 2340x1080
    assertEquals(
        PreviewFrameSize(1440, 1080),
        PreviewLayoutMapper.computePreviewFrameSize(2340, 1080, "4:3"),
    )
    assertEquals(
        PreviewFrameSize(1920, 1080),
        PreviewLayoutMapper.computePreviewFrameSize(2340, 1080, "16:9"),
    )
    assertEquals(
        PreviewFrameSize(1080, 1080),
        PreviewLayoutMapper.computePreviewFrameSize(2340, 1080, "1:1"),
    )
  }
}
