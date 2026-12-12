package com.shutterly.camera

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Leading + trailing coalescing throttler for native camera bridge events.
 *
 * Emits immediately when at least [minIntervalMs] has elapsed since the previous emission, and
 * coalesces bursts inside the window so the latest value is flushed once the window expires.
 */
internal class EventThrottler<T : Any>(
    private val scope: CoroutineScope,
    private val minIntervalMs: Long,
    private val clockMs: () -> Long,
    private val areEquivalent: (T, T) -> Boolean = { a, b -> a == b },
    private val onEmit: (T) -> Unit,
) {
  private val lock = Any()
  private var lastEmitMs = 0L
  private var lastEmittedValue: T? = null
  private var pendingValue: T? = null
  private var flushJob: Job? = null

  fun submit(value: T) {
    var immediateValue: T? = null

    synchronized(lock) {
      val prev = lastEmittedValue
      if (minIntervalMs <= 0L) {
        if (prev == null || !areEquivalent(prev, value)) {
          lastEmitMs = clockMs()
          lastEmittedValue = value
          immediateValue = value
        }
        return@synchronized
      }

      val now = clockMs()
      val elapsed = if (prev != null) (now - lastEmitMs).coerceAtLeast(0L) else minIntervalMs

      if (elapsed >= minIntervalMs) {
        val isDuplicate = prev != null && pendingValue == null && areEquivalent(prev, value)
        flushJob?.cancel()
        flushJob = null
        pendingValue = null
        if (!isDuplicate) {
          lastEmitMs = now
          lastEmittedValue = value
          immediateValue = value
        }
      } else {
        if (prev != null && pendingValue == null && areEquivalent(prev, value)) {
          return@synchronized
        }
        pendingValue = value
        if (flushJob?.isActive != true) {
          val remainingMs = (minIntervalMs - elapsed).coerceAtLeast(1L)
          flushJob =
              scope.launch {
                delay(remainingMs)
                flushPending()
              }
        }
      }
    }

    if (immediateValue != null) {
      onEmit(immediateValue)
    }
  }

  fun reset() {
    synchronized(lock) {
      flushJob?.cancel()
      flushJob = null
      pendingValue = null
      lastEmittedValue = null
      lastEmitMs = 0L
    }
  }

  private fun flushPending() {
    val valueToEmit: T? =
        synchronized(lock) {
          val next = pendingValue
          pendingValue = null
          flushJob = null
          if (next == null) {
            return@synchronized null
          }
          val prev = lastEmittedValue
          if (prev != null && areEquivalent(prev, next)) {
            return@synchronized null
          }
          lastEmitMs = clockMs()
          lastEmittedValue = next
          next
        }

    if (valueToEmit != null) {
      onEmit(valueToEmit)
    }
  }
}
