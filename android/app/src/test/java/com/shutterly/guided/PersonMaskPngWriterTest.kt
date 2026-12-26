package com.shutterly.guided

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonMaskPngWriterTest {

  @Test
  fun `cutout keeps source RGB and multiplies alpha by mask confidence`() {
    val source = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt())
    val mask = floatArrayOf(1f, 0.5f)

    val cutout =
        PersonMaskPngWriter.compositeCutoutPixels(
            sourcePixels = source,
            sourceWidth = 2,
            sourceHeight = 1,
            maskWidth = 2,
            maskHeight = 1,
            channels = 1,
            sample = { index -> mask[index] },
        )

    assertEquals(0xFF, (cutout[0] ushr 24) and 0xFF)
    assertEquals(0xFFFF0000.toInt(), cutout[0])
    assertEquals(127, (cutout[1] ushr 24) and 0xFF)
    assertEquals((127 shl 24) or 0x00FF00, cutout[1])
  }

  @Test
  fun `cutout preserves RGB while alpha fades to transparent background`() {
    val source = intArrayOf(0xFF123456.toInt(), 0xFFabcdef.toInt())
    val mask = floatArrayOf(0f, 0.25f)

    val cutout =
        PersonMaskPngWriter.compositeCutoutPixels(
            sourcePixels = source,
            sourceWidth = 2,
            sourceHeight = 1,
            maskWidth = 2,
            maskHeight = 1,
            channels = 1,
            sample = { index -> mask[index] },
        )

    assertEquals(0, (cutout[0] ushr 24) and 0xFF)
    assertEquals(0x00123456, cutout[0] and 0x00FFFFFF)
    assertEquals(63, (cutout[1] ushr 24) and 0xFF)
    assertEquals(0x00ABCDEF, cutout[1] and 0x00FFFFFF)
  }

  @Test
  fun `cutout scales mask dimensions and reads first channel only`() {
    val source = IntArray(4) { index -> 0xFF000000.toInt() or (index * 0x111111) }
    // 1x1 mask with 3 channels: only the first channel is confidence.
    val mask = floatArrayOf(0.8f, 0.1f, 0.9f)

    val cutout =
        PersonMaskPngWriter.compositeCutoutPixels(
            sourcePixels = source,
            sourceWidth = 2,
            sourceHeight = 2,
            maskWidth = 1,
            maskHeight = 1,
            channels = 3,
            sample = { index -> mask[index] },
        )

    assertArrayEquals(
        intArrayOf(
            (204 shl 24) or 0x00,
            (204 shl 24) or 0x111111,
            (204 shl 24) or 0x222222,
            (204 shl 24) or 0x333333,
        ),
        cutout,
    )
  }

  @Test
  fun `cutout clamps invalid mask samples and respects existing source alpha`() {
    val source = intArrayOf(0x80FF0000.toInt(), 0xFF00FF00.toInt())

    val cutout =
        PersonMaskPngWriter.compositeCutoutPixels(
            sourcePixels = source,
            sourceWidth = 2,
            sourceHeight = 1,
            maskWidth = 2,
            maskHeight = 1,
            channels = 1,
            sample = { index -> if (index == 0) 2f else Float.NaN },
        )

    assertEquals(0x80, (cutout[0] ushr 24) and 0xFF)
    assertEquals(0, (cutout[1] ushr 24) and 0xFF)
  }

  @Test
  fun `cutout degrades to empty output for invalid dimensions`() {
    assertTrue(
        PersonMaskPngWriter.compositeCutoutPixels(
                sourcePixels = intArrayOf(0xFF000000.toInt()),
                sourceWidth = 0,
                sourceHeight = 1,
                maskWidth = 1,
                maskHeight = 1,
                channels = 1,
                sample = { 1f },
            )
            .isEmpty(),
    )
  }
}
