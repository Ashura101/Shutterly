package com.shutterly.guided

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedAutoCaptureStateMachineTest {

  private fun config(
      enabled: Boolean = true,
      threshold: Float = 0.8f,
      exit: Float = 0.6f,
      holdMs: Long = 500L,
      countdownMs: Long = 1_000L,
      cooldownMs: Long = 2_000L,
      minConfidence: Float = 0.5f,
  ) =
      AutoCaptureConfig(
          enabled = enabled,
          captureThreshold = threshold,
          captureExitThreshold = exit,
          stabilityHoldMs = holdMs,
          countdownMs = countdownMs,
          cooldownMs = cooldownMs,
          minPoseConfidence = minConfidence,
      )

  @Test
  fun `stability hold countdown trigger and cooldown follow the configured timeline`() {
    val machine = AutoCaptureStateMachine(config())
    assertEquals(AutoCaptureState.SEARCHING, machine.currentState)

    val t0 = machine.update(nowMs = 0L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.ALIGNING, t0.state)
    assertFalse(t0.shouldCapture)
    assertNull(t0.countdownSeconds)

    val t499 = machine.update(nowMs = 499L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.ALIGNING, t499.state)
    assertFalse(t499.shouldCapture)

    val t500 = machine.update(nowMs = 500L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COUNTDOWN, t500.state)
    assertEquals(1, t500.countdownSeconds)
    assertFalse(t500.shouldCapture)

    val t1000 = machine.update(nowMs = 1_000L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COUNTDOWN, t1000.state)
    assertEquals(1, t1000.countdownSeconds)
    assertFalse(t1000.shouldCapture)

    val t1500 = machine.update(nowMs = 1_500L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COOLDOWN, t1500.state)
    assertTrue(t1500.shouldCapture)
    assertNull(t1500.countdownSeconds)

    val t1600 = machine.update(nowMs = 1_600L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COOLDOWN, t1600.state)
    assertFalse(t1600.shouldCapture)
    assertTrue(t1600.cooldownRemainingMs > 0L)

    val t3500 = machine.update(nowMs = 3_500L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.ALIGNING, t3500.state)
    assertFalse("cooldown expiry must require a fresh stability window", t3500.shouldCapture)

    val t3999 = machine.update(nowMs = 3_999L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.ALIGNING, t3999.state)
    assertFalse(t3999.shouldCapture)

    val t4000 = machine.update(nowMs = 4_000L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COUNTDOWN, t4000.state)
    assertFalse(t4000.shouldCapture)

    val t5000 = machine.update(nowMs = 5_000L, score = 0.9f, confidence = 0.9f)
    assertTrue(t5000.shouldCapture)
  }

  @Test
  fun `score dip below exit threshold cancels countdown and requires a new hold window`() {
    val machine = AutoCaptureStateMachine(config())
    machine.update(nowMs = 0L, score = 0.9f, confidence = 0.9f)
    val countdown = machine.update(nowMs = 500L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COUNTDOWN, countdown.state)

    val cancelled = machine.update(nowMs = 700L, score = 0.55f, confidence = 0.9f)
    assertEquals(AutoCaptureState.ALIGNING, cancelled.state)
    assertNull(cancelled.countdownSeconds)
    assertFalse(cancelled.shouldCapture)

    // Score between exit (0.6) and enter (0.8) must not re-arm stability.
    val belowEnter = machine.update(nowMs = 800L, score = 0.7f, confidence = 0.9f)
    assertEquals(AutoCaptureState.ALIGNING, belowEnter.state)
    assertNull(belowEnter.countdownSeconds)

    // Re-arming needs a full stability hold window from 900 ms.
    val rearm = machine.update(nowMs = 900L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.ALIGNING, rearm.state)
    val almost = machine.update(nowMs = 1_399L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.ALIGNING, almost.state)
    val restarted = machine.update(nowMs = 1_400L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COUNTDOWN, restarted.state)
    assertFalse(restarted.shouldCapture)
  }

  @Test
  fun `hysteresis keeps countdown alive between exit and enter thresholds`() {
    val machine = AutoCaptureStateMachine(config())
    machine.update(nowMs = 0L, score = 0.9f, confidence = 0.9f)
    val countdown = machine.update(nowMs = 500L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COUNTDOWN, countdown.state)

    val held = machine.update(nowMs = 1_000L, score = 0.65f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COUNTDOWN, held.state)
    assertFalse(held.shouldCapture)

    val triggered = machine.update(nowMs = 1_500L, score = 0.65f, confidence = 0.9f)
    assertTrue(triggered.shouldCapture)
  }

  @Test
  fun `cooldown latch suppresses duplicate triggers even while score stays high`() {
    val machine =
        AutoCaptureStateMachine(config(holdMs = 100L, countdownMs = 100L, cooldownMs = 1_000L))
    val triggerTimes = mutableListOf<Long>()
    var nowMs = 0L
    while (nowMs <= 1_500L) {
      val update = machine.update(nowMs, score = 0.95f, confidence = 0.95f)
      if (update.shouldCapture) triggerTimes.add(nowMs)
      nowMs += 100L
    }
    assertEquals(listOf(200L, 1_400L), triggerTimes)
  }

  @Test
  fun `low confidence reports searching and cancels latch`() {
    val machine = AutoCaptureStateMachine(config())
    machine.update(nowMs = 0L, score = 0.9f, confidence = 0.9f)
    val countdown = machine.update(nowMs = 500L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COUNTDOWN, countdown.state)

    val lost = machine.update(nowMs = 600L, score = 0.9f, confidence = 0.2f)
    assertEquals(AutoCaptureState.SEARCHING, lost.state)
    assertNull(lost.countdownSeconds)
    assertFalse(lost.shouldCapture)
  }

  @Test
  fun `zero countdown triggers as soon as stability hold completes`() {
    val machine = AutoCaptureStateMachine(config(holdMs = 100L, countdownMs = 0L))
    val first = machine.update(nowMs = 0L, score = 0.9f, confidence = 0.9f)
    assertFalse(first.shouldCapture)
    val second = machine.update(nowMs = 100L, score = 0.9f, confidence = 0.9f)
    assertTrue(second.shouldCapture)
  }

  @Test
  fun `countdown seconds round up while large countdown is active`() {
    val machine = AutoCaptureStateMachine(config(holdMs = 0L, countdownMs = 1_500L))
    val started = machine.update(nowMs = 0L, score = 0.9f, confidence = 0.9f)
    assertEquals(AutoCaptureState.COUNTDOWN, started.state)
    assertEquals(2, started.countdownSeconds)

    val mid = machine.update(nowMs = 500L, score = 0.9f, confidence = 0.9f)
    assertEquals(1, mid.countdownSeconds)
    val nearEnd = machine.update(nowMs = 1_000L, score = 0.9f, confidence = 0.9f)
    assertEquals(1, nearEnd.countdownSeconds)
    val triggered = machine.update(nowMs = 1_500L, score = 0.9f, confidence = 0.9f)
    assertTrue(triggered.shouldCapture)
  }

  @Test
  fun `manual override latches cooldown when enabled and stays disabled otherwise`() {
    val enabled = AutoCaptureStateMachine(config())
    enabled.update(nowMs = 0L, score = 0.9f, confidence = 0.9f)
    val manual = enabled.onManualCapture(nowMs = 100L)
    assertEquals(AutoCaptureState.COOLDOWN, manual.state)
    assertEquals(2_000L, manual.cooldownRemainingMs)
    assertFalse(manual.shouldCapture)

    val blocked = enabled.update(nowMs = 500L, score = 0.95f, confidence = 0.95f)
    assertEquals(AutoCaptureState.COOLDOWN, blocked.state)
    assertFalse(blocked.shouldCapture)

    val expired = enabled.update(nowMs = 2_100L, score = 0.95f, confidence = 0.95f)
    assertEquals(AutoCaptureState.ALIGNING, expired.state)
    assertFalse(expired.shouldCapture)

    val disabled = AutoCaptureStateMachine(config(enabled = false))
    val disabledUpdate = disabled.update(nowMs = 0L, score = 1f, confidence = 1f)
    assertEquals(AutoCaptureState.DISABLED, disabledUpdate.state)
    assertFalse(disabledUpdate.shouldCapture)
    val disabledManual = disabled.onManualCapture(nowMs = 100L)
    assertEquals(AutoCaptureState.DISABLED, disabledManual.state)
    assertFalse(disabledManual.shouldCapture)
  }
}
