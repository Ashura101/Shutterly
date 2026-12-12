package com.shutterly.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrientationMathTest {

  @Test
  fun `computeFromGravity detects upright portrait level state`() {
    val sample =
        OrientationMath.computeFromGravity(
            gx = 0.05f,
            gy = 9.81f,
            gz = 0.0f,
            previousOrientationDegrees = 0,
            timestampMs = 100L,
        )

    assertEquals(0, sample.orientationDegrees)
    assertFalse(sample.isFlat)
    assertTrue(sample.isLevel)
    assertTrue(kotlin.math.abs(sample.levelOffsetDegrees) <= 1.5)
  }

  @Test
  fun `computeFromGravity snaps landscape left and right with level offset`() {
    val landscapeLeft =
        OrientationMath.computeFromGravity(
            gx = 9.81f,
            gy = 0.1f,
            gz = 0.0f,
            previousOrientationDegrees = 0,
            timestampMs = 200L,
        )
    assertEquals(90, landscapeLeft.orientationDegrees)
    assertTrue(landscapeLeft.isLevel)

    val landscapeRight =
        OrientationMath.computeFromGravity(
            gx = -9.81f,
            gy = 0.1f,
            gz = 0.0f,
            previousOrientationDegrees = 0,
            timestampMs = 300L,
        )
    assertEquals(270, landscapeRight.orientationDegrees)
    assertTrue(landscapeRight.isLevel)
  }

  @Test
  fun `computeFromGravity applies hysteresis near 45 degree boundary`() {
    // At 50 degrees from upright, hysteresis (57 deg) keeps previous 0 deg snap
    val nearBoundary =
        OrientationMath.computeFromGravity(
            gx = 7.5f,
            gy = 6.3f,
            gz = 0.0f,
            previousOrientationDegrees = 0,
            timestampMs = 400L,
        )
    assertEquals(0, nearBoundary.orientationDegrees)
    assertFalse(nearBoundary.isLevel)
  }

  @Test
  fun `computeFromGravity marks phone lying flat and preserves previous snap`() {
    val flat =
        OrientationMath.computeFromGravity(
            gx = 0.2f,
            gy = 0.2f,
            gz = 9.8f,
            previousOrientationDegrees = 90,
            timestampMs = 500L,
        )
    assertTrue(flat.isFlat)
    assertFalse(flat.isLevel)
    assertEquals(90, flat.orientationDegrees)
  }
}
