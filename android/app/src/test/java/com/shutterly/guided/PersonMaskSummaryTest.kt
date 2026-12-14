package com.shutterly.guided

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersonMaskSummaryTest {

  @Test
  fun `summarizes coverage and normalized bounds for a centered person`() {
    val width = 8
    val height = 8
    val mask = FloatArray(width * height)

    for (y in 2 until 6) {
      for (x in 1 until 5) {
        mask[y * width + x] = 0.9f
      }
    }

    val summary =
        PersonMaskSummarizer.summarize(width, height, channels = 1) { index -> mask[index] }

    assertEquals(width, summary.width)
    assertEquals(height, summary.height)
    assertEquals(16f / 64f, summary.coverage, 1e-6f)
    assertEquals(1f / 8f, summary.bounds!!.left, 1e-6f)
    assertEquals(2f / 8f, summary.bounds!!.top, 1e-6f)
    assertEquals(5f / 8f, summary.bounds!!.right, 1e-6f)
    assertEquals(6f / 8f, summary.bounds!!.bottom, 1e-6f)
  }

  @Test
  fun `threshold ignores low confidence pixels and empty masks have no bounds`() {
    val maskBytes = floatArrayOf(0.2f, 0.49f, 0.5f, 0.8f)

    val summary =
        PersonMaskSummarizer.summarize(2, 2, channels = 1) { index -> maskBytes[index] }
    assertEquals(2, (summary.coverage * 4f).toInt())
    assertEquals(0f, summary.bounds!!.left, 1e-6f)
    assertEquals(0.5f, summary.bounds!!.top, 1e-6f)
    assertEquals(1f, summary.bounds!!.right, 1e-6f)
    assertEquals(1f, summary.bounds!!.bottom, 1e-6f)

    val empty = PersonMaskSummarizer.summarize(2, 2, channels = 1) { 0.1f }
    assertEquals(0f, empty.coverage, 1e-6f)
    assertNull(empty.bounds)
  }

  @Test
  fun `multi channel masks read the first channel per pixel`() {
    val width = 2
    val height = 1
    val values = floatArrayOf(0.9f, 0.1f, 0.1f, 0.9f)

    val summary =
        PersonMaskSummarizer.summarize(width, height, channels = 2) { index -> values[index] }

    assertEquals(0.5f, summary.coverage, 1e-6f)
    assertEquals(0f, summary.bounds!!.left, 1e-6f)
    assertEquals(0.5f, summary.bounds!!.right, 1e-6f)
  }

  @Test
  fun `invalid mask dimensions degrade to empty summary`() {
    val summary = PersonMaskSummarizer.summarize(0, 10, channels = 1) { 1f }
    assertEquals(PersonMaskSummary.EMPTY, summary)
  }
}
