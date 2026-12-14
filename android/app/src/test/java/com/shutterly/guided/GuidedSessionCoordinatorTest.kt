package com.shutterly.guided

import com.shutterly.camera.CameraAnalysisFrame
import com.shutterly.camera.CameraFrameSink
import com.shutterly.camera.CameraSessionManager
import com.shutterly.camera.GuidedFrameStreamStatus
import com.shutterly.media.GuidedAttempt
import com.shutterly.media.GuidedReference
import com.shutterly.media.GuidedSession
import com.shutterly.media.GuidedSessionRepository
import com.shutterly.media.GuidedSessionStatus
import com.shutterly.media.RecordGuidedAttemptRequest
import com.shutterly.media.ReferenceAnalysisState
import com.shutterly.media.ReferenceSignature
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineScope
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
class GuidedSessionCoordinatorTest {

  private class FakeCaptureTrigger : GuidedCaptureTrigger {
    var calls = 0
    var failure: Throwable? = null
    var lensFacing = "BACK"

    override suspend fun capture(): GuidedCaptureResult {
      calls += 1
      failure?.let { throw it }
      return GuidedCaptureResult(
          mediaUri = "content://media/guided/$calls",
          capturedAtMs = 5_000L + calls,
          lensFacing = lensFacing,
      )
    }
  }

  private class FakeAnalyzer : GuidedFrameStreamAnalyzer {
    var started = false
    var closed = false
    var analyzeCalls = 0
    var startFailure: Throwable? = null
    var onAnalyze: ((GuidedFrameListener) -> Unit)? = null

    override fun start() {
      startFailure?.let { throw it }
      started = true
    }

    override val isReady: Boolean
      get() = started && !closed

    override fun analyze(frame: CameraAnalysisFrame, listener: GuidedFrameListener) {
      analyzeCalls += 1
      onAnalyze?.invoke(listener)
    }

    override fun close() {
      closed = true
    }
  }

  private class RecordingListener : GuidedSessionListener {
    val guidance = mutableListOf<Triple<String, String, GuidanceSnapshot>>()
    val captures = mutableListOf<Triple<String?, String?, GuidedCaptureOutcome>>()
    val sessions = mutableListOf<Pair<GuidedSession, GuidedSessionUpdateReason>>()

    override fun onGuidanceUpdated(
        sessionId: String,
        referenceId: String,
        snapshot: GuidanceSnapshot,
    ) {
      guidance += Triple(sessionId, referenceId, snapshot)
    }

    override fun onGuidedCaptureCompleted(
        sessionId: String?,
        attemptId: String?,
        outcome: GuidedCaptureOutcome,
    ) {
      captures += Triple(sessionId, attemptId, outcome)
    }

    override fun onGuidedSessionUpdated(
        session: GuidedSession,
        reason: GuidedSessionUpdateReason,
    ) {
      sessions += session to reason
    }
  }

  private fun reference(
      id: String = "ref_1",
      state: ReferenceAnalysisState = ReferenceAnalysisState.READY,
      signature: ReferenceSignature? = GuidedTestFixtures.referenceSignature(),
  ): GuidedReference =
      GuidedReference(
          id = id,
          title = id,
          imageUri = "file:///managed/$id/source.jpg",
          thumbnailUri = null,
          widthPx = 1000,
          heightPx = 1500,
          aspectRatio = 1000f / 1500f,
          tags = emptyList(),
          analysisState = state,
          signature = signature,
          createdAtMs = 1L,
          updatedAtMs = 1L,
      )

  private fun session(
      id: String = "session_1",
      referenceIds: List<String> = listOf("ref_1"),
      activeReferenceId: String? = "ref_1",
      status: GuidedSessionStatus = GuidedSessionStatus.ACTIVE,
      attempts: List<GuidedAttempt> = emptyList(),
  ): GuidedSession =
      GuidedSession(
          id = id,
          title = "Guided session",
          referenceIds = referenceIds,
          activeReferenceId = activeReferenceId,
          attempts = attempts,
          status = status,
          startedAtMs = 1L,
          updatedAtMs = 1L,
      )

  private fun streamStatus(
      isEnabled: Boolean = true,
      isAnalyzerAttached: Boolean = true,
  ): GuidedFrameStreamStatus =
      GuidedFrameStreamStatus(
          isEnabled = isEnabled,
          isAnalyzerAttached = isAnalyzerAttached,
          targetFps = 20,
          cameraId = "0",
          lensFacing = "BACK",
          framesDispatched = 0,
          framesThrottled = 0,
          framesDroppedBusy = 0,
      )

  private fun testSettings(
      autoCaptureEnabled: Boolean = false,
      stabilityHoldMs: Long = 800L,
      countdownMs: Long = 1_500L,
      cooldownMs: Long = 3_000L,
  ): GuidedRuntimeSettings =
      GuidedRuntimeSettings(
          autoCaptureEnabled = autoCaptureEnabled,
          captureThreshold = 0.7f,
          captureExitThreshold = 0.5f,
          stabilityHoldMs = stabilityHoldMs,
          countdownMs = countdownMs,
          cooldownMs = cooldownMs,
          minPoseConfidence = 0.3f,
      )

  private fun coordinator(
      scope: CoroutineScope,
      repository: GuidedSessionRepository,
      manager: CameraSessionManager,
      analyzer: FakeAnalyzer,
      trigger: FakeCaptureTrigger,
      settings: GuidedRuntimeSettings = testSettings(),
      engineFactory: ((ReferenceSignature, GuidedGuidanceConfig) -> GuidedGuidanceEngine)? = null,
  ): GuidedSessionCoordinator {
    val coordinator =
        if (engineFactory != null) {
          GuidedSessionCoordinator(
              cameraSessionManager = manager,
              repository = repository,
              scope = scope,
              captureTrigger = trigger,
              analyzerFactory = { analyzer },
              initialSettings = settings,
              engineFactory = engineFactory,
          )
        } else {
          GuidedSessionCoordinator(
              cameraSessionManager = manager,
              repository = repository,
              scope = scope,
              captureTrigger = trigger,
              analyzerFactory = { analyzer },
              initialSettings = settings,
          )
        }
    return coordinator
  }

  private fun coordinatorMocks(): Pair<GuidedSessionRepository, CameraSessionManager> {
    val repository = mockk<GuidedSessionRepository>()
    val manager = mockk<CameraSessionManager>()
    coEvery { manager.startGuidedFrameStream(any(), any()) } returns streamStatus()
    coEvery { manager.stopGuidedFrameStream() } returns
        streamStatus(isEnabled = false, isAnalyzerAttached = false)
    return repository to manager
  }

  @Test
  fun `start attaches native frame stream, throttles guidance, and manual capture records attempt`() =
      runTest {
        val (repository, manager) = coordinatorMocks()
        val sinkSlot = slot<CameraFrameSink>()
        coEvery { manager.startGuidedFrameStream(capture(sinkSlot), any()) } returns streamStatus()
        val created = session()
        val ready = reference()
        val recordedSession =
            created.copy(
                attempts =
                    listOf(
                        GuidedAttempt(
                            attemptId = "attempt_1",
                            mediaUri = "content://media/guided/1",
                            capturedAtMs = 5_001L,
                            matchScore = 0.99f,
                            autoCaptured = false,
                            lensFacing = "BACK",
                        )
                    ),
            )
        val attemptRequestSlot = slot<RecordGuidedAttemptRequest>()

        coEvery { repository.createSession(any()) } returns created
        coEvery { repository.getReference("ref_1") } returns ready
        coEvery { repository.recordAttempt(capture(attemptRequestSlot)) } returns recordedSession

        val analyzer = FakeAnalyzer()
        val trigger = FakeCaptureTrigger()
        val listener = RecordingListener()
        val coordinator = coordinator(this, repository, manager, analyzer, trigger)
        coordinator.listener = listener

        val started =
            coordinator.startSession(
                GuidedStartSessionRequest(
                    referenceIds = listOf(" ref_1 "),
                    title = "Night",
                ),
            )

        assertEquals(created, started)
        assertTrue(analyzer.started)
        assertEquals("session_1", coordinator.activeSessionId)
        assertEquals("ref_1", coordinator.activeReferenceId)
        coVerify(exactly = 1) { manager.startGuidedFrameStream(any(), 20) }
        assertEquals(
            GuidedSessionUpdateReason.SESSION_STARTED,
            listener.sessions.single().second,
        )

        val frame = mockk<CameraAnalysisFrame>(relaxed = true)
        val sink = sinkSlot.captured

        analyzer.onAnalyze = {
          it.onFrameAnalyzed(GuidedTestFixtures.observation(timestampMs = 0L))
        }
        sink.onFrame(frame)
        analyzer.onAnalyze = {
          it.onFrameAnalyzed(GuidedTestFixtures.observation(timestampMs = 50L))
        }
        sink.onFrame(frame)
        analyzer.onAnalyze = {
          it.onFrameAnalyzed(GuidedTestFixtures.observation(timestampMs = 150L))
        }
        sink.onFrame(frame)

        assertEquals(3, analyzer.analyzeCalls)
        assertEquals(2, listener.guidance.size)
        assertEquals(listOf(0L, 150L), listener.guidance.map { it.third.timestampMs })
        assertTrue(listener.guidance.all { it.first == "session_1" && it.second == "ref_1" })
        assertEquals(AutoCaptureState.DISABLED, listener.guidance.last().third.autoCaptureState)

        assertTrue(coordinator.triggerManualCapture())
        advanceUntilIdle()

        assertEquals(1, trigger.calls)
        val recorded = attemptRequestSlot.captured
        assertEquals("session_1", recorded.sessionId)
        assertEquals("content://media/guided/1", recorded.mediaUri)
        assertFalse(recorded.autoCaptured)
        assertEquals("BACK", recorded.lensFacing)
        assertEquals("ref_1", recorded.referenceId)
        assertNotNull(recorded.matchScore)
        assertTrue(recorded.matchScore!! > 0.9f)

        assertTrue(
            listener.sessions.any { it.second == GuidedSessionUpdateReason.ATTEMPT_RECORDED },
        )
        val capture = listener.captures.single()
        assertEquals("session_1", capture.first)
        assertEquals("attempt_1", capture.second)
        assertFalse(capture.third.automatic)
        assertTrue(capture.third.success)
        assertEquals("content://media/guided/1", capture.third.mediaUri)
      }

  @Test
  fun `auto capture triggers once after stability countdown and records automatic attempt`() =
      runTest {
        val (repository, manager) = coordinatorMocks()
        val sinkSlot = slot<CameraFrameSink>()
        coEvery { manager.startGuidedFrameStream(capture(sinkSlot), any()) } returns streamStatus()
        val created = session()
        val ready = reference()
        val recordedSession =
            created.copy(
                attempts =
                    listOf(
                        GuidedAttempt(
                            attemptId = "attempt_auto_1",
                            mediaUri = "content://media/guided/1",
                            capturedAtMs = 5_001L,
                            matchScore = 0.99f,
                            autoCaptured = true,
                            lensFacing = "BACK",
                        )
                    ),
            )
        val attemptRequestSlot = slot<RecordGuidedAttemptRequest>()
        coEvery { repository.createSession(any()) } returns created
        coEvery { repository.getReference("ref_1") } returns ready
        coEvery { repository.recordAttempt(capture(attemptRequestSlot)) } returns recordedSession

        val analyzer = FakeAnalyzer()
        val trigger = FakeCaptureTrigger()
        val listener = RecordingListener()
        val coordinator =
            coordinator(
                scope = this,
                repository = repository,
                manager = manager,
                analyzer = analyzer,
                trigger = trigger,
                settings =
                    testSettings(
                        autoCaptureEnabled = true,
                        stabilityHoldMs = 100L,
                        countdownMs = 100L,
                        cooldownMs = 1_000L,
                    ),
            )
        coordinator.listener = listener
        coordinator.startSession(GuidedStartSessionRequest(referenceIds = listOf("ref_1")))

        val frame = mockk<CameraAnalysisFrame>(relaxed = true)
        val sink = sinkSlot.captured
        listOf(0L, 100L, 200L, 300L).forEach { timestamp ->
          analyzer.onAnalyze = {
            it.onFrameAnalyzed(GuidedTestFixtures.observation(timestampMs = timestamp))
          }
          sink.onFrame(frame)
        }
        advanceUntilIdle()

        assertEquals(1, trigger.calls)
        assertTrue(attemptRequestSlot.captured.autoCaptured)
        val capture = listener.captures.single()
        assertTrue(capture.third.automatic)
        assertTrue(capture.third.success)
        assertEquals("attempt_auto_1", capture.second)
        assertEquals(
            AutoCaptureState.COOLDOWN,
            listener.guidance.last().third.autoCaptureState,
        )
      }

  @Test
  fun `terminal auto-capture state transition is emitted inside the guidance throttle window`() =
      runTest {
        val (repository, manager) = coordinatorMocks()
        val sinkSlot = slot<CameraFrameSink>()
        coEvery { manager.startGuidedFrameStream(capture(sinkSlot), any()) } returns streamStatus()
        val created = session()
        val ready = reference()
        val recordedSession =
            created.copy(
                attempts =
                    listOf(
                        GuidedAttempt(
                            attemptId = "attempt_auto_1",
                            mediaUri = "content://media/guided/1",
                            capturedAtMs = 5_001L,
                            matchScore = 0.99f,
                            autoCaptured = true,
                            lensFacing = "BACK",
                            referenceId = "ref_1",
                        )
                    ),
            )
        coEvery { repository.createSession(any()) } returns created
        coEvery { repository.getReference("ref_1") } returns ready
        coEvery { repository.recordAttempt(any()) } returns recordedSession

        val analyzer = FakeAnalyzer()
        val trigger = FakeCaptureTrigger()
        val listener = RecordingListener()
        val coordinator =
            coordinator(
                scope = this,
                repository = repository,
                manager = manager,
                analyzer = analyzer,
                trigger = trigger,
                settings =
                    testSettings(
                        autoCaptureEnabled = true,
                        stabilityHoldMs = 0L,
                        countdownMs = 50L,
                        cooldownMs = 1_000L,
                    ),
            )
        coordinator.listener = listener
        coordinator.startSession(GuidedStartSessionRequest(referenceIds = listOf("ref_1")))

        val frame = mockk<CameraAnalysisFrame>(relaxed = true)
        val sink = sinkSlot.captured
        listOf(0L, 50L).forEach { timestamp ->
          analyzer.onAnalyze = {
            it.onFrameAnalyzed(GuidedTestFixtures.observation(timestampMs = timestamp))
          }
          sink.onFrame(frame)
        }
        advanceUntilIdle()

        assertEquals(1, trigger.calls)
        assertEquals(listOf(0L, 50L), listener.guidance.map { it.third.timestampMs })
        assertEquals(AutoCaptureState.COUNTDOWN, listener.guidance[0].third.autoCaptureState)
        assertEquals(AutoCaptureState.COOLDOWN, listener.guidance[1].third.autoCaptureState)
      }

  @Test
  fun `start validates active state, target fps, references, and readiness`() = runTest {
    val (repository, manager) = coordinatorMocks()
    val analyzer = FakeAnalyzer()
    val trigger = FakeCaptureTrigger()
    val coordinator = coordinator(this, repository, manager, analyzer, trigger)

    val invalidFps =
        runCatching {
          coordinator.startSession(
              GuidedStartSessionRequest(referenceIds = listOf("ref_1"), targetFps = 0),
          )
        }.exceptionOrNull()
    assertTrue(invalidFps is IllegalArgumentException)

    val emptyRefs =
        runCatching { coordinator.startSession(GuidedStartSessionRequest()) }.exceptionOrNull()
    assertTrue(emptyRefs is IllegalArgumentException)

    coEvery { repository.createSession(any()) } returns session()
    coEvery { repository.getReference("ref_1") } returns
        reference(state = ReferenceAnalysisState.PENDING, signature = null)
    val notReady =
        runCatching {
          coordinator.startSession(GuidedStartSessionRequest(referenceIds = listOf("ref_1")))
        }.exceptionOrNull()
    assertTrue(notReady is IllegalStateException)
    assertFalse(analyzer.started)
    coVerify(exactly = 0) { manager.startGuidedFrameStream(any(), any()) }

    val unusableSignature =
        GuidedTestFixtures.referenceSignature(
            landmarks =
                GuidedTestFixtures.withLandmark(
                    GuidedTestFixtures.standardPose(),
                    GuidedPoseLandmarks.LEFT_HIP,
                    0.56f,
                    0.60f,
                    visibility = 0f,
                ),
        )
    coEvery { repository.getReference("ref_1") } returns
        reference(state = ReferenceAnalysisState.READY, signature = unusableSignature)
    val unusable =
        runCatching {
          coordinator.startSession(GuidedStartSessionRequest(referenceIds = listOf("ref_1")))
        }.exceptionOrNull()
    assertTrue(unusable is IllegalStateException)
    assertFalse(analyzer.started)

    coEvery { repository.getReference("ref_1") } returns reference()
    coordinator.startSession(GuidedStartSessionRequest(referenceIds = listOf("ref_1")))
    val alreadyActive =
        runCatching {
          coordinator.startSession(GuidedStartSessionRequest(referenceIds = listOf("ref_1")))
        }.exceptionOrNull()
    assertTrue(alreadyActive is IllegalStateException)
  }

  @Test
  fun `start resumes existing active session and analyzer start failure cleans up`() = runTest {
    val (repository, manager) = coordinatorMocks()
    val created = session()
    val ready = reference()
    coEvery { repository.getSession("session_1") } returns created
    coEvery { repository.getReference("ref_1") } returns ready

    val failingAnalyzer = FakeAnalyzer().apply { startFailure = IllegalStateException("model") }
    val failingCoordinator =
        coordinator(this, repository, manager, failingAnalyzer, FakeCaptureTrigger())
    val failure =
        runCatching {
          failingCoordinator.startSession(
              GuidedStartSessionRequest(sessionId = "session_1", targetFps = 15),
          )
        }.exceptionOrNull()
    assertTrue(failure is IllegalStateException)
    assertTrue(failingAnalyzer.closed)
    assertNull(failingCoordinator.activeSessionId)
    coVerify(exactly = 1) { manager.stopGuidedFrameStream() }

    val analyzer = FakeAnalyzer()
    val coordinator = coordinator(this, repository, manager, analyzer, FakeCaptureTrigger())
    val resumed =
        coordinator.startSession(
            GuidedStartSessionRequest(sessionId = "session_1", targetFps = 15),
        )
    assertEquals(created, resumed)
    coVerify(exactly = 1) { manager.startGuidedFrameStream(any(), 15) }
    coVerify(exactly = 0) { repository.createSession(any()) }
  }

  @Test
  fun `stop completes session, closes analyzer, and detaches frame stream`() = runTest {
    val (repository, manager) = coordinatorMocks()
    val analyzer = FakeAnalyzer()
    val coordinator = coordinator(this, repository, manager, analyzer, FakeCaptureTrigger())
    val listener = RecordingListener()
    coordinator.listener = listener
    val created = session()
    val completed =
        created.copy(status = GuidedSessionStatus.COMPLETED, completedAtMs = 99L)
    coEvery { repository.createSession(any()) } returns created
    coEvery { repository.getReference("ref_1") } returns reference()
    coEvery { repository.getSession("session_1") } returns created
    coEvery { repository.completeSession("session_1") } returns completed

    coordinator.startSession(GuidedStartSessionRequest(referenceIds = listOf("ref_1")))
    val stopped = coordinator.stopSession()

    assertEquals(completed, stopped)
    assertTrue(analyzer.closed)
    assertNull(coordinator.activeSessionId)
    coVerify(exactly = 1) { manager.stopGuidedFrameStream() }
    assertEquals(
        GuidedSessionUpdateReason.SESSION_STOPPED,
        listener.sessions.last().second,
    )
    assertNull(coordinator.stopSession())
  }

  @Test
  fun `selectActiveReference requires READY reference and swaps engine for active session`() =
      runTest {
        val (repository, manager) = coordinatorMocks()
        val created =
            session(referenceIds = listOf("ref_1", "ref_2"), activeReferenceId = "ref_1")
        val updated = created.copy(activeReferenceId = "ref_2")
        val readyOne = reference("ref_1")
        val readyTwo =
            reference(
                "ref_2",
                signature =
                    GuidedTestFixtures.referenceSignature(
                        landmarks = GuidedTestFixtures.transformPose(scale = 1.1f),
                    ),
            )
        coEvery { repository.createSession(any()) } returns created
        coEvery { repository.getReference("ref_1") } returns readyOne
        coEvery { repository.getReference("ref_2") } returns readyTwo
        coEvery { repository.selectActiveReference("session_1", "ref_2") } returns updated

        val capturedSignatures = mutableListOf<ReferenceSignature>()
        val analyzer = FakeAnalyzer()
        val coordinator =
            coordinator(
                scope = this,
                repository = repository,
                manager = manager,
                analyzer = analyzer,
                trigger = FakeCaptureTrigger(),
                engineFactory = { signature, config ->
                  capturedSignatures += signature
                  GuidedGuidanceEngine(signature, config)
                },
            )
        val listener = RecordingListener()
        coordinator.listener = listener
        coordinator.startSession(
            GuidedStartSessionRequest(
                referenceIds = listOf("ref_1", "ref_2"),
                activeReferenceId = "ref_1",
            ),
        )
        assertEquals(1, capturedSignatures.size)

        val selected = coordinator.selectActiveReference("session_1", "ref_2")
        assertEquals(updated, selected)
        assertEquals("ref_2", coordinator.activeReferenceId)
        assertEquals(2, capturedSignatures.size)
        assertEquals(readyTwo.signature, capturedSignatures.last())
        assertEquals(
            GuidedSessionUpdateReason.REFERENCE_SELECTED,
            listener.sessions.last().second,
        )
        assertEquals("ref_2", listener.sessions.last().first.activeReferenceId)

        val pending = reference("ref_3", state = ReferenceAnalysisState.PENDING, signature = null)
        coEvery { repository.getReference("ref_3") } returns pending
        val notReady =
            runCatching { coordinator.selectActiveReference("session_1", "ref_3") }
                .exceptionOrNull()
        assertTrue(notReady is IllegalStateException)
        coVerify(exactly = 0) { repository.selectActiveReference("session_1", "ref_3") }
        coVerify(exactly = 0) { repository.selectActiveReference("session_1", "ref_1") }
      }

  @Test
  fun `configure updates settings, rebuilds active engine, and rejects invalid ranges`() = runTest {
    val (repository, manager) = coordinatorMocks()
    val created = session()
    coEvery { repository.createSession(any()) } returns created
    coEvery { repository.getReference("ref_1") } returns reference()
    val configs = mutableListOf<GuidedGuidanceConfig>()
    val analyzer = FakeAnalyzer()
    val coordinator =
        coordinator(
            scope = this,
            repository = repository,
            manager = manager,
            analyzer = analyzer,
            trigger = FakeCaptureTrigger(),
            settings = testSettings(),
            engineFactory = { signature, config ->
              configs += config
              GuidedGuidanceEngine(signature, config)
            },
        )

        val configuredBeforeStart =
            coordinator.configure(
                GuidedRuntimeSettingsPatch(
                    autoCaptureEnabled = true,
                    captureThreshold = 0.8f,
                    smoothingAlpha = 0.5f,
                ),
            )
        assertTrue(configuredBeforeStart.autoCaptureEnabled)
        assertEquals(0.8f, configuredBeforeStart.captureThreshold)
        assertEquals(0.5f, configuredBeforeStart.smoothingAlpha)
        assertEquals(0, configs.size)
        assertEquals(configuredBeforeStart, coordinator.getCaptureSettings())

        coordinator.startSession(GuidedStartSessionRequest(referenceIds = listOf("ref_1")))
        assertEquals(1, configs.size)

        val updated =
            coordinator.configure(
                GuidedRuntimeSettingsPatch(
                    countdownMs = 250L,
                    horizontalTolerance = 0.12f,
                    cueHysteresisRatio = 0.8f,
                ),
            )

        assertEquals(250L, updated.countdownMs)
        assertEquals(0.12f, updated.toGuidanceConfig().matchConfig.horizontalTolerance)
        assertEquals(2, configs.size)
        assertEquals(250L, configs.last().autoCapture.countdownMs)
        assertEquals(0.12f, configs.last().matchConfig.horizontalTolerance)
        assertEquals(0.8f, configs.last().cueHysteresisRatio)
        assertEquals(updated, coordinator.getCaptureSettings())

        val invalid =
            runCatching {
              coordinator.configure(GuidedRuntimeSettingsPatch(captureExitThreshold = 0.95f))
            }.exceptionOrNull()
        assertTrue(invalid is IllegalArgumentException)
        assertEquals(updated, coordinator.getCaptureSettings())
      }

  @Test
  fun `triggerManualCapture returns false without active session and close detaches native stream`() =
      runTest {
        val (repository, manager) = coordinatorMocks()
        val analyzer = FakeAnalyzer()
        val coordinator = coordinator(this, repository, manager, analyzer, FakeCaptureTrigger())
        assertFalse(coordinator.triggerManualCapture())

        coEvery { repository.createSession(any()) } returns session()
        coEvery { repository.getReference("ref_1") } returns reference()
        coordinator.startSession(GuidedStartSessionRequest(referenceIds = listOf("ref_1")))
        coordinator.close()

        assertNull(coordinator.activeSessionId)
        assertTrue(analyzer.closed)
        coVerify(exactly = 1) { manager.stopGuidedFrameStream() }
      }
}
