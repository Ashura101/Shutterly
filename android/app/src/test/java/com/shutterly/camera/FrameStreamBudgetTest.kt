package com.shutterly.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameStreamBudgetTest {

  @Test
  fun `admits first frame and throttles frames inside the target interval`() {
    val budget = FrameStreamBudget(targetFps = 10, clockMs = { 0L })

    assertEquals(FrameAdmission.ADMITTED, budget.tryAcquire(1_000L))
    budget.release()

    assertEquals(FrameAdmission.THROTTLED, budget.tryAcquire(1_050L))
    assertEquals(FrameAdmission.THROTTLED, budget.tryAcquire(1_099L))
    assertEquals(FrameAdmission.ADMITTED, budget.tryAcquire(1_100L))
    budget.release()

    val stats = budget.snapshot()
    assertEquals(2L, stats.dispatched)
    assertEquals(2L, stats.throttled)
    assertEquals(0L, stats.droppedBusy)
  }

  @Test
  fun `drops stale frames while a previous frame is still in flight`() {
    val budget = FrameStreamBudget(targetFps = 30, clockMs = { 0L })

    assertEquals(FrameAdmission.ADMITTED, budget.tryAcquire(1_000L))
    // A slow engine still owns the previous frame: never queue, drop instead.
    assertEquals(FrameAdmission.BUSY_DROPPED, budget.tryAcquire(1_500L))
    assertEquals(FrameAdmission.BUSY_DROPPED, budget.tryAcquire(2_000L))
    budget.release()

    assertEquals(FrameAdmission.ADMITTED, budget.tryAcquire(2_100L))
    budget.release()

    val stats = budget.snapshot()
    assertEquals(2L, stats.dispatched)
    assertEquals(0L, stats.throttled)
    assertEquals(2L, stats.droppedBusy)
  }

  @Test
  fun `backwards clock jumps are throttled and recover on the next forward frame`() {
    val budget = FrameStreamBudget(targetFps = 20, clockMs = { 0L })

    assertEquals(FrameAdmission.ADMITTED, budget.tryAcquire(5_000L))
    budget.release()

    assertEquals(FrameAdmission.THROTTLED, budget.tryAcquire(4_000L))
    assertEquals(FrameAdmission.ADMITTED, budget.tryAcquire(5_050L))
    budget.release()

    assertEquals(1L, budget.snapshot().throttled)
  }

  @Test
  fun `target fps is clamped and reset clears lifecycle counters`() {
    val low = FrameStreamBudget(targetFps = 0)
    val high = FrameStreamBudget(targetFps = 500)
    assertEquals(FrameStreamBudget.MIN_TARGET_FPS, low.targetFps)
    assertEquals(FrameStreamBudget.MAX_TARGET_FPS, high.targetFps)

    high.tryAcquire(1_000L)
    high.release()
    high.reset()

    val stats = high.snapshot()
    assertEquals(0L, stats.dispatched)
    assertFalse(high.tryAcquire(1_000L) == FrameAdmission.BUSY_DROPPED)
    assertTrue(high.snapshot().dispatched >= 1L)
  }
}
