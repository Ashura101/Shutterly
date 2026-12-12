package com.shutterly.camera

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EventThrottlerTest {

  @Test
  fun `emits leading edge immediately and coalesces rapid bursts to trailing edge`() = runTest {
    val emitted = mutableListOf<Int>()
    val throttler =
        EventThrottler<Int>(
            scope = this,
            minIntervalMs = 50L,
            clockMs = { testScheduler.currentTime },
            onEmit = { emitted.add(it) },
        )

    throttler.submit(1)
    assertEquals(listOf(1), emitted)

    // Rapid updates within the 50ms window
    advanceTimeBy(10L)
    throttler.submit(2)
    advanceTimeBy(10L)
    throttler.submit(3)
    advanceTimeBy(10L)
    throttler.submit(4)

    // Still inside 50ms window -> only leading value emitted so far
    assertEquals(listOf(1), emitted)

    // Advance past remaining 20ms -> trailing value (4) flushes once
    advanceTimeBy(20L)
    runCurrent()
    assertEquals(listOf(1, 4), emitted)

    // Duplicate trailing submission does not re-emit
    throttler.submit(4)
    advanceUntilIdle()
    assertEquals(listOf(1, 4), emitted)
  }

  @Test
  fun `reset cancels pending trailing emission`() = runTest {
    val emitted = mutableListOf<String>()
    val throttler =
        EventThrottler<String>(
            scope = this,
            minIntervalMs = 50L,
            clockMs = { testScheduler.currentTime },
            onEmit = { emitted.add(it) },
        )

    throttler.submit("A")
    advanceTimeBy(10L)
    throttler.submit("B")
    throttler.reset()
    advanceUntilIdle()

    assertEquals(listOf("A"), emitted)
  }
}
