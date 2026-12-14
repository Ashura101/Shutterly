package com.shutterly.guided

import com.shutterly.camera.CameraFlashMode
import com.shutterly.camera.CameraSessionManager
import com.shutterly.camera.CapturePhotoOptions
import com.shutterly.camera.PhotoCaptureResult
import com.shutterly.media.PreservedExifMetadata
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GuidedAutoCaptureControllerTest {

  private val fixtures = GuidedTestFixtures

  private fun engine(
      autoConfig: AutoCaptureConfig = defaultAutoConfig(),
      smoothingAlpha: Float = 1f,
  ) =
      GuidedGuidanceEngine(
          reference = fixtures.referenceSignature(),
          config = GuidedGuidanceConfig(smoothingAlpha = smoothingAlpha, autoCapture = autoConfig),
      )

  private fun defaultAutoConfig(
      enabled: Boolean = true,
      holdMs: Long = 100L,
      countdownMs: Long = 100L,
      cooldownMs: Long = 1_000L,
  ) =
      AutoCaptureConfig(
          enabled = enabled,
          captureThreshold = 0.7f,
          captureExitThreshold = 0.5f,
          stabilityHoldMs = holdMs,
          countdownMs = countdownMs,
          cooldownMs = cooldownMs,
          minPoseConfidence = 0.3f,
      )

  private class FakeCaptureTrigger : GuidedCaptureTrigger {
    var calls: Int = 0
    var failure: Throwable? = null
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun capture(): GuidedCaptureResult {
      calls += 1
      gate?.await()
      failure?.let { throw it }
      return GuidedCaptureResult(
          mediaUri = "content://media/guided/${calls}",
          capturedAtMs = 1_000L + calls,
          lensFacing = "BACK",
      )
    }
  }

  private class RecordingListener : GuidedAutoCaptureListener {
    val snapshots = mutableListOf<GuidanceSnapshot>()
    val outcomes = mutableListOf<GuidedCaptureOutcome>()

    override fun onGuidanceUpdated(snapshot: GuidanceSnapshot) {
      snapshots.add(snapshot)
    }

    override fun onGuidedCaptureCompleted(outcome: GuidedCaptureOutcome) {
      outcomes.add(outcome)
    }
  }

  @Test
  fun `auto capture triggers once after stability and countdown then respects cooldown`() = runTest {
    val trigger = FakeCaptureTrigger()
    val listener = RecordingListener()
    val controller =
        GuidedAutoCaptureController(
            guidanceEngine = engine(),
            captureTrigger = trigger,
            scope = this,
            listener = listener,
        )

    val aligning = controller.handleObservation(fixtures.observation(timestampMs = 0L))
    assertEquals(AutoCaptureState.ALIGNING, aligning.autoCaptureState)
    val countdown = controller.handleObservation(fixtures.observation(timestampMs = 100L))
    assertEquals(AutoCaptureState.COUNTDOWN, countdown.autoCaptureState)
    assertNotNull(countdown.countdownSeconds)
    advanceUntilIdle()
    assertEquals(0, trigger.calls)

    val triggered = controller.handleObservation(fixtures.observation(timestampMs = 200L))
    assertEquals(AutoCaptureState.COOLDOWN, triggered.autoCaptureState)
    advanceUntilIdle()
    assertEquals(1, trigger.calls)
    assertEquals(1, listener.outcomes.size)
    val outcome = listener.outcomes.single()
    assertTrue(outcome.automatic)
    assertTrue(outcome.success)
    assertEquals("content://media/guided/1", outcome.mediaUri)
    assertTrue((outcome.matchScore ?: 0f) > 0.9f)

    // Frames inside cooldown must not trigger a duplicate.
    val cooling = controller.handleObservation(fixtures.observation(timestampMs = 300L))
    assertEquals(AutoCaptureState.COOLDOWN, cooling.autoCaptureState)
    advanceUntilIdle()
    assertEquals(1, trigger.calls)

    // Cooldown expires at 1200 ms and requires a fresh stability + countdown window.
    val rearm = controller.handleObservation(fixtures.observation(timestampMs = 1_200L))
    assertEquals(AutoCaptureState.ALIGNING, rearm.autoCaptureState)
    val secondCountdown = controller.handleObservation(fixtures.observation(timestampMs = 1_300L))
    assertEquals(AutoCaptureState.COUNTDOWN, secondCountdown.autoCaptureState)
    controller.handleObservation(fixtures.observation(timestampMs = 1_400L))
    advanceUntilIdle()
    assertEquals(2, trigger.calls)
    assertEquals(2, listener.outcomes.size)
    assertEquals(7, listener.snapshots.size)
  }

  @Test
  fun `manual capture override works while auto capture is disabled`() = runTest {
    val trigger = FakeCaptureTrigger()
    val listener = RecordingListener()
    val controller =
        GuidedAutoCaptureController(
            guidanceEngine = engine(defaultAutoConfig(enabled = false)),
            captureTrigger = trigger,
            scope = this,
            listener = listener,
        )

    val snapshot = controller.handleObservation(fixtures.observation(timestampMs = 0L))
    assertEquals(AutoCaptureState.DISABLED, snapshot.autoCaptureState)
    advanceUntilIdle()
    assertEquals(0, trigger.calls)

    assertTrue(controller.triggerManualCapture(nowMs = 50L))
    advanceUntilIdle()
    assertEquals(1, trigger.calls)
    val outcome = listener.outcomes.single()
    assertFalse(outcome.automatic)
    assertTrue(outcome.success)
    assertEquals("content://media/guided/1", outcome.mediaUri)
  }

  @Test
  fun `manual capture latches cooldown so auto capture does not immediately double fire`() = runTest {
    val trigger = FakeCaptureTrigger()
    val controller =
        GuidedAutoCaptureController(
            guidanceEngine = engine(),
            captureTrigger = trigger,
            scope = this,
        )

    assertTrue(controller.triggerManualCapture(nowMs = 500L))
    advanceUntilIdle()
    assertEquals(1, trigger.calls)
    assertEquals(AutoCaptureState.COOLDOWN, controller.lastSnapshot?.autoCaptureState)

    val duringCooldown = controller.handleObservation(fixtures.observation(timestampMs = 1_000L))
    assertEquals(AutoCaptureState.COOLDOWN, duringCooldown.autoCaptureState)
    advanceUntilIdle()
    assertEquals(1, trigger.calls)

    val expired = controller.handleObservation(fixtures.observation(timestampMs = 1_500L))
    assertEquals(AutoCaptureState.ALIGNING, expired.autoCaptureState)
    val countdown = controller.handleObservation(fixtures.observation(timestampMs = 1_600L))
    assertEquals(AutoCaptureState.COUNTDOWN, countdown.autoCaptureState)
    controller.handleObservation(fixtures.observation(timestampMs = 1_700L))
    advanceUntilIdle()
    assertEquals(2, trigger.calls)
  }

  @Test
  fun `capture in flight guard rejects overlapping manual capture and reports failure`() = runTest {
    val trigger = FakeCaptureTrigger()
    trigger.gate = CompletableDeferred()
    val listener = RecordingListener()
    val controller =
        GuidedAutoCaptureController(
            guidanceEngine = engine(defaultAutoConfig(enabled = false)),
            captureTrigger = trigger,
            scope = this,
            listener = listener,
        )
    assertTrue(controller.triggerManualCapture(nowMs = 0L))
    assertFalse(controller.triggerManualCapture(nowMs = 10L))
    advanceUntilIdle()
    assertEquals(1, trigger.calls)
    trigger.gate?.complete(Unit)
    advanceUntilIdle()
    assertEquals(1, listener.outcomes.size)
    assertTrue(listener.outcomes.single().success)

    val failingTrigger = FakeCaptureTrigger()
    failingTrigger.failure = IllegalStateException("shutter busy")
    val failingListener = RecordingListener()
    val failingController =
        GuidedAutoCaptureController(
            guidanceEngine = engine(defaultAutoConfig(enabled = false)),
            captureTrigger = failingTrigger,
            scope = this,
            listener = failingListener,
        )
    assertTrue(failingController.triggerManualCapture(nowMs = 100L))
    advanceUntilIdle()
    val failed = failingListener.outcomes.single()
    assertFalse(failed.success)
    assertEquals("shutter busy", failed.errorMessage)
    assertNull(failed.mediaUri)
  }

  @Test
  fun `controller factory wires capture trigger directly to CameraSessionManager capturePhoto`() =
      runTest {
        val manager = mockk<CameraSessionManager>()
        val options = CapturePhotoOptions()
        val photo =
            PhotoCaptureResult(
                mediaUri = "content://media/saved/42",
                thumbnailUri = null,
                thumbnailWidth = 0,
                thumbnailHeight = 0,
                displayName = "SHT_test.jpg",
                relativePath = "Pictures/Shutterly",
                fileSizeBytes = 123L,
                width = 4080,
                height = 3060,
                captureDurationMs = 50L,
                capturedAtMs = 9_999L,
                cameraId = "0",
                lensFacing = "BACK",
                aspectRatio = "4:3",
                flashMode = CameraFlashMode.OFF,
                exif = PreservedExifMetadata(orientation = 0, rotationDegrees = 0),
            )
        coEvery { manager.capturePhoto(options = options, onShutter = null) } returns photo

        val trigger = CameraSessionManagerCaptureTrigger(manager, options)
        val result = trigger.capture()
        assertEquals("content://media/saved/42", result.mediaUri)
        assertEquals(9_999L, result.capturedAtMs)
        assertEquals("BACK", result.lensFacing)
        coVerify(exactly = 1) { manager.capturePhoto(options = options, onShutter = null) }

        val controller =
            GuidedAutoCaptureController.forCameraSession(
                cameraSessionManager = manager,
                guidanceEngine = engine(defaultAutoConfig(enabled = false)),
                scope = this,
                captureOptions = options,
            )
        assertTrue(controller.triggerManualCapture(nowMs = 1L))
        advanceUntilIdle()
        coVerify(exactly = 2) { manager.capturePhoto(options = options, onShutter = null) }
      }

  @Test
  fun `rejected manual capture during in-flight capture does not mutate cooldown or snapshot`() =
      runTest {
        val trigger = FakeCaptureTrigger()
        trigger.gate = CompletableDeferred()
        val controller =
            GuidedAutoCaptureController(
                guidanceEngine =
                    engine(
                        defaultAutoConfig(
                            enabled = true,
                            holdMs = 100L,
                            countdownMs = 100L,
                            cooldownMs = 1_000L,
                        ),
                    ),
                captureTrigger = trigger,
                scope = this,
            )

        assertTrue(controller.triggerManualCapture(nowMs = 0L))
        val firstSnapshot = controller.lastSnapshot
        assertEquals(0L, firstSnapshot?.timestampMs)
        assertEquals(AutoCaptureState.COOLDOWN, firstSnapshot?.autoCaptureState)

        // Second press while the first capture is still in flight must be a no-op.
        assertFalse(controller.triggerManualCapture(nowMs = 10L))
        assertEquals(0L, controller.lastSnapshot?.timestampMs)
        assertEquals(AutoCaptureState.COOLDOWN, controller.lastSnapshot?.autoCaptureState)

        trigger.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, trigger.calls)

        // Cooldown was latched at t=0 for 1000 ms, so t=1005 expires rather than staying stuck
        // at a cooldown extended by the rejected press (which would expire at 1010).
        val afterCooldown = controller.handleObservation(fixtures.observation(timestampMs = 1_005L))
        assertEquals(AutoCaptureState.ALIGNING, afterCooldown.autoCaptureState)
      }

  @Test
  fun `manual shutter clock advances with the same monotonic timeline as frames after sleep`() =
      runTest {
        var nowMs = 10_000L
        val trigger = FakeCaptureTrigger()
        val controller =
            GuidedAutoCaptureController(
                guidanceEngine = engine(defaultAutoConfig(cooldownMs = 1_000L)),
                captureTrigger = trigger,
                scope = this,
                clockMs = { nowMs },
            )

        assertTrue(controller.triggerManualCapture())
        advanceUntilIdle()
        assertEquals(1, trigger.calls)

        nowMs = 11_001L
        val frame = controller.handleObservation(fixtures.observation(timestampMs = nowMs))
        assertEquals(AutoCaptureState.ALIGNING, frame.autoCaptureState)
      }

}
