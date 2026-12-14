package com.shutterly.bridge

import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableArray
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.ReadableType
import com.facebook.react.bridge.WritableArray
import com.facebook.react.bridge.WritableMap
import com.shutterly.bridge.guided.GuidedBridgeMapper
import com.shutterly.bridge.guided.GuidedReferenceSourceOpener
import com.shutterly.bridge.guided.OpenedGuidedReferenceSource
import com.shutterly.guided.AutoCaptureState
import com.shutterly.guided.DistanceCue
import com.shutterly.guided.GuidanceSnapshot
import com.shutterly.guided.GuidedCaptureOutcome
import com.shutterly.guided.GuidedReferencePreparationService
import com.shutterly.guided.GuidedRuntimeSettings
import com.shutterly.guided.GuidedRuntimeSettingsPatch
import com.shutterly.guided.GuidedSessionController
import com.shutterly.guided.GuidedSessionListener
import com.shutterly.guided.GuidedSessionUpdateReason
import com.shutterly.guided.GuidedStartSessionRequest
import com.shutterly.guided.HorizontalCue
import com.shutterly.guided.VerticalCue
import com.shutterly.media.GuidedAttempt
import com.shutterly.media.GuidedReference
import com.shutterly.media.GuidedSession
import com.shutterly.media.GuidedSessionRepository
import com.shutterly.media.GuidedSessionStatus
import com.shutterly.media.ImportGuidedReferenceStreamRequest
import com.shutterly.media.ReferenceAnalysisState
import com.shutterly.media.ReferenceSignature
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NativeGuidedModuleTest {

  private class RecordingEventSink : GuidedBridgeEventSink {
    val guidance = mutableListOf<WritableMap>()
    val captures = mutableListOf<WritableMap>()
    val sessions = mutableListOf<WritableMap>()

    override fun emitGuidanceUpdated(payload: WritableMap) {
      guidance += payload
    }

    override fun emitGuidedCaptureCompleted(payload: WritableMap) {
      captures += payload
    }

    override fun emitGuidedSessionUpdated(payload: WritableMap) {
      sessions += payload
    }
  }

  private class FakeController : GuidedSessionController {
    override var listener: GuidedSessionListener? = null
    override var activeSessionId: String? = null
    override var activeReferenceId: String? = null

    var settings = GuidedRuntimeSettings()
    var startResult: GuidedSession? = null
    var startFailure: Throwable? = null
    var startRequest: GuidedStartSessionRequest? = null
    var stopResult: GuidedSession? = null
    var stopRequest: Pair<String?, Boolean>? = null
    var selectResult: GuidedSession? = null
    var selectRequest: Pair<String, String>? = null
    var configureFailure: Throwable? = null
    var configurePatch: GuidedRuntimeSettingsPatch? = null
    var manualResult = true
    var closed = false

    override fun getCaptureSettings(): GuidedRuntimeSettings = settings

    override suspend fun startSession(request: GuidedStartSessionRequest): GuidedSession {
      startRequest = request
      startFailure?.let { throw it }
      return startResult ?: throw IllegalStateException("No start result configured.")
    }

    override suspend fun stopSession(sessionId: String?, complete: Boolean): GuidedSession? {
      stopRequest = sessionId to complete
      return stopResult
    }

    override suspend fun selectActiveReference(
        sessionId: String,
        referenceId: String,
    ): GuidedSession {
      selectRequest = sessionId to referenceId
      return selectResult ?: throw IllegalStateException("No select result configured.")
    }

    override suspend fun configure(
        patch: GuidedRuntimeSettingsPatch,
    ): GuidedRuntimeSettings {
      configurePatch = patch
      configureFailure?.let { throw it }
      settings = settings.apply(patch)
      return settings
    }

    override fun triggerManualCapture(): Boolean = manualResult

    override fun close() {
      closed = true
    }
  }

  private class Harness(
      val module: NativeGuidedModule,
      val promise: Promise,
      val repository: GuidedSessionRepository,
      val controller: FakeController,
      val preparation: GuidedReferencePreparationService,
      val mapper: GuidedBridgeMapper,
      val eventSink: RecordingEventSink,
      val reactContext: ReactApplicationContext,
  )

  private fun reference(
      id: String = "ref_1",
      state: ReferenceAnalysisState = ReferenceAnalysisState.PENDING,
      signature: ReferenceSignature? = null,
  ): GuidedReference =
      GuidedReference(
          id = id,
          title = "Reference",
          imageUri = "file:///managed/$id/source.jpg",
          thumbnailUri = null,
          widthPx = 1000,
          heightPx = 1500,
          aspectRatio = 1000f / 1500f,
          tags = emptyList(),
          analysisState = state,
          signature = signature,
          createdAtMs = 10L,
          updatedAtMs = 20L,
      )

  private fun attempt(): GuidedAttempt =
      GuidedAttempt(
          attemptId = "attempt_1",
          mediaUri = "content://media/1",
          capturedAtMs = 5000L,
          matchScore = 0.9f,
          autoCaptured = true,
          lensFacing = "BACK",
      )

  private fun session(
      id: String = "session_1",
      status: GuidedSessionStatus = GuidedSessionStatus.ACTIVE,
      attempts: List<GuidedAttempt> = emptyList(),
      activeReferenceId: String? = "ref_1",
  ): GuidedSession =
      GuidedSession(
          id = id,
          title = "Shoot",
          referenceIds = listOf("ref_1", "ref_2"),
          activeReferenceId = activeReferenceId,
          attempts = attempts,
          status = status,
          startedAtMs = 100L,
          updatedAtMs = 200L,
          completedAtMs = if (status == GuidedSessionStatus.COMPLETED) 300L else null,
      )

  private fun harness(
      scope: TestScope,
      sourceOpener: GuidedReferenceSourceOpener =
          GuidedReferenceSourceOpener {
            OpenedGuidedReferenceSource(
                ByteArrayInputStream(byteArrayOf(1, 2, 3)),
                "picker.jpg",
            )
          },
      controller: FakeController = FakeController(),
  ): Harness {
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)
    val repository = mockk<GuidedSessionRepository>()
    val preparation = mockk<GuidedReferencePreparationService>()
    val mapper = mockk<GuidedBridgeMapper>()
    val eventSink = RecordingEventSink()
    val promise = mockk<Promise>(relaxed = true)
    val module =
        NativeGuidedModule(
            reactContext = reactContext,
            repository = repository,
            coordinator = controller,
            preparationService = preparation,
            sourceOpener = sourceOpener,
            mapper = mapper,
            dispatcher = StandardTestDispatcher(scope.testScheduler),
            eventSink = eventSink,
        )
    return Harness(
        module,
        promise,
        repository,
        controller,
        preparation,
        mapper,
        eventSink,
        reactContext,
    )
  }

  @Test
  fun `lists, imports from stream, updates, deletes, and prepares references`() = runTest {
    val harness = harness(this)
    val existing = reference("ref_1")
    val imported =
        reference(
            "ref_imported",
            state = ReferenceAnalysisState.PENDING,
        ).copy(sourceDisplayName = "picker.jpg", sourceUri = "content://picker/1")
    val renamed = imported.copy(title = "Renamed", updatedAtMs = 30L)
    val tagged = renamed.copy(tags = listOf("studio"), updatedAtMs = 40L)
    val prepared =
        tagged.copy(
            analysisState = ReferenceAnalysisState.READY,
            signature = ReferenceSignature(confidence = 0.8f),
            updatedAtMs = 50L,
        )
    val requestSlot = slot<ImportGuidedReferenceStreamRequest>()
    val bytesSlot = slot<ByteArray>()
    val refsArray = mockk<WritableArray>()
    val importedMap = mockk<WritableMap>()
    val taggedMap = mockk<WritableMap>()
    val preparedMap = mockk<WritableMap>()

    coEvery { harness.repository.listReferences() } returns listOf(existing)
    coEvery {
      harness.repository.importReference(any<InputStream>(), capture(requestSlot))
    } answers {
      bytesSlot.captured = firstArg<InputStream>().readBytes()
      imported
    }
    coEvery { harness.repository.getReference("ref_imported") } returns imported
    coEvery { harness.repository.renameReference("ref_imported", "Renamed") } returns renamed
    coEvery { harness.repository.updateReferenceTags("ref_imported", listOf("studio")) } returns
        tagged
    coEvery { harness.repository.deleteReference("ref_imported") } returns true
    coEvery { harness.preparation.prepare("ref_imported") } returns prepared
    every { harness.mapper.toWritableArray(listOf(existing)) } returns refsArray
    every { harness.mapper.toWritableMap(imported) } returns importedMap
    every { harness.mapper.toWritableMap(tagged) } returns taggedMap
    every { harness.mapper.toWritableMap(prepared) } returns preparedMap

    harness.module.listReferences(harness.promise)
    harness.module.importReference(
        mockReadableMap(
            strings =
                mapOf(
                    "sourceUri" to "content://picker/1",
                    "title" to "Studio",
                ),
            arrays = mapOf("tags" to mockReadableArray(listOf(" portrait "))),
        ),
        harness.promise,
    )
    harness.module.updateReference(
        mockReadableMap(
            strings = mapOf("referenceId" to " ref_imported ", "title" to " Renamed "),
            arrays = mapOf("tags" to mockReadableArray(listOf("studio"))),
        ),
        harness.promise,
    )
    harness.module.deleteReference(" ref_imported ", harness.promise)
    harness.module.prepareReferenceCutout(" ref_imported ", harness.promise)
    advanceUntilIdle()

    assertEquals("picker.jpg", requestSlot.captured.sourceDisplayName)
    assertEquals("content://picker/1", requestSlot.captured.sourceUri)
    assertEquals("Studio", requestSlot.captured.title)
    assertEquals(listOf(" portrait "), requestSlot.captured.tags)
    assertArrayEquals(byteArrayOf(1, 2, 3), bytesSlot.captured)
    coVerify(exactly = 1) {
      harness.repository.renameReference("ref_imported", "Renamed")
    }
    coVerify(exactly = 1) {
      harness.repository.updateReferenceTags("ref_imported", listOf("studio"))
    }
    verify(exactly = 1) { harness.promise.resolve(refsArray) }
    verify(exactly = 1) { harness.promise.resolve(importedMap) }
    verify(exactly = 1) { harness.promise.resolve(taggedMap) }
    verify(exactly = 1) { harness.promise.resolve(preparedMap) }
    verify(exactly = 1) { harness.promise.resolve(true) }
    verify(exactly = 0) {
      harness.promise.reject(any<String>(), any<String>(), any<Throwable>())
    }
    harness.module.invalidate()
  }

  @Test
  fun `manages session lifecycle, config, manual capture, attempts, and forwards events`() =
      runTest {
    val harness = harness(this)
    val started = session()
    val stopped = session(status = GuidedSessionStatus.COMPLETED)
    val selected = session(activeReferenceId = "ref_2")
    val withAttempt = session(attempts = listOf(attempt()))
    val startedMap = mockk<WritableMap>()
    val stoppedMap = mockk<WritableMap>()
    val selectedMap = mockk<WritableMap>()
    val configMap = mockk<WritableMap>()
    val attemptsArray = mockk<WritableArray>()
    val guidanceEventMap = mockk<WritableMap>()
    val captureEventMap = mockk<WritableMap>()
    val sessionEventMap = mockk<WritableMap>()
    val mapper = harness.mapper

    harness.controller.startResult = started
    harness.controller.stopResult = stopped
    harness.controller.selectResult = selected
    coEvery { harness.repository.getSession("session_1") } returns withAttempt
    every { mapper.toWritableMap(started) } returns startedMap
    every { mapper.toWritableMap(stopped) } returns stoppedMap
    every { mapper.toWritableMap(selected) } returns selectedMap
    every { mapper.toWritableMap(any<GuidedRuntimeSettings>()) } returns configMap
    every { mapper.toWritableAttemptsArray(any<List<GuidedAttempt>>()) } returns attemptsArray
    val snapshot =
        GuidanceSnapshot(
            timestampMs = 1234L,
            overallScore = 0.9f,
            confidence = 0.8f,
            distanceCue = DistanceCue.GOOD,
            horizontalCue = HorizontalCue.CENTERED,
            verticalCue = VerticalCue.CENTERED,
            poseCorrectionHint = null,
            countdownSeconds = 1,
            autoCaptureState = AutoCaptureState.COUNTDOWN,
        )
    val outcome =
        GuidedCaptureOutcome(
            automatic = false,
            success = true,
            matchScore = 0.9f,
            capturedAtMs = 5000L,
            mediaUri = "content://media/1",
            lensFacing = "BACK",
        )
    every { mapper.toWritableMap(snapshot, "session_1", "ref_1") } returns guidanceEventMap
    every { mapper.toWritableMap(outcome, "session_1", "attempt_1") } returns captureEventMap
    every {
      mapper.toWritableMap(stopped, GuidedSessionUpdateReason.SESSION_STOPPED)
    } returns sessionEventMap

    harness.module.startGuidedSession(
        mockReadableMap(
            strings = mapOf("title" to " Shoot "),
            numbers = mapOf("targetFps" to 20.4),
            arrays = mapOf("referenceIds" to mockReadableArray(listOf(" ref_1 ", "ref_2"))),
        ),
        harness.promise,
    )
    harness.module.stopGuidedSession(
        mockReadableMap(
            strings = mapOf("sessionId" to " session_1 "),
            booleans = mapOf("completeSession" to false),
        ),
        harness.promise,
    )
    harness.module.selectActiveReference(
        mockReadableMap(
            strings = mapOf("sessionId" to " session_1 ", "referenceId" to " ref_2 "),
        ),
        harness.promise,
    )
    harness.module.configureGuidedCapture(
        mockReadableMap(
            booleans = mapOf("autoCaptureEnabled" to false),
            numbers =
                mapOf(
                    "captureThreshold" to 0.82,
                    "stabilityHoldMs" to 900.4,
                    "smoothingAlpha" to 0.5,
                ),
        ),
        harness.promise,
    )
    harness.module.getGuidedCaptureConfig(harness.promise)
    harness.module.triggerManualGuidedCapture(harness.promise)
    harness.module.getGuidedSessionAttempts(" session_1 ", harness.promise)
    advanceUntilIdle()

    val startRequest = harness.controller.startRequest!!
    assertEquals(listOf(" ref_1 ", "ref_2"), startRequest.referenceIds)
    assertEquals("Shoot", startRequest.title)
    assertEquals(20, startRequest.targetFps)
    assertEquals("session_1" to false, harness.controller.stopRequest)
    assertEquals("session_1" to "ref_2", harness.controller.selectRequest)
    assertEquals(false, harness.controller.configurePatch?.autoCaptureEnabled)
    assertEquals(0.82f, harness.controller.configurePatch?.captureThreshold)
    assertEquals(900L, harness.controller.configurePatch?.stabilityHoldMs)
    assertEquals(0.5f, harness.controller.configurePatch?.smoothingAlpha)
    verify(exactly = 1) { harness.promise.resolve(startedMap) }
    verify(exactly = 1) { harness.promise.resolve(stoppedMap) }
    verify(exactly = 1) { harness.promise.resolve(selectedMap) }
    verify(exactly = 2) { harness.promise.resolve(configMap) }
    verify(exactly = 1) { harness.promise.resolve(attemptsArray) }
    verify(exactly = 1) { harness.promise.resolve(true) }

    val listener = harness.controller.listener!!
    listener.onGuidanceUpdated("session_1", "ref_1", snapshot)
    listener.onGuidedCaptureCompleted("session_1", "attempt_1", outcome)
    listener.onGuidedSessionUpdated(stopped, GuidedSessionUpdateReason.SESSION_STOPPED)
    assertEquals(listOf(guidanceEventMap), harness.eventSink.guidance)
    assertEquals(listOf(captureEventMap), harness.eventSink.captures)
    assertEquals(listOf(sessionEventMap), harness.eventSink.sessions)

    harness.module.invalidate()
    assertNull(harness.controller.listener)
    assertTrue(harness.controller.closed)
  }

  @Test
  fun `validates arguments and maps domain errors to guided error codes`() = runTest {
    val harness = harness(this)
    val failure = IOException("disk full")

    coEvery { harness.repository.listReferences() } throws failure
    harness.module.listReferences(harness.promise)
    harness.module.importReference(
        mockReadableMap(numbers = mapOf("sourceUri" to 4.0)),
        harness.promise,
    )
    harness.module.updateReference(
        mockReadableMap(strings = mapOf("referenceId" to "ref_1")),
        harness.promise,
    )
    harness.module.startGuidedSession(
        mockReadableMap(numbers = mapOf("targetFps" to Double.NaN)),
        harness.promise,
    )
    harness.module.selectActiveReference(
        mockReadableMap(strings = mapOf("sessionId" to "session_1", "referenceId" to " ")),
        harness.promise,
    )
    harness.module.deleteReference(" ", harness.promise)
    harness.module.prepareReferenceCutout(" ", harness.promise)
    harness.module.getGuidedSessionAttempts(" ", harness.promise)
    harness.module.configureGuidedCapture(
        mockReadableMap(numbers = mapOf("captureThreshold" to Double.POSITIVE_INFINITY)),
        harness.promise,
    )
    advanceUntilIdle()

    verify { harness.promise.reject(NativeGuidedModule.ERROR_IO, "disk full", failure) }
    verify(exactly = 5) {
      harness.promise.reject(
          NativeGuidedModule.ERROR_INVALID_ARGUMENT,
          any<String>(),
          any<Throwable>(),
      )
    }
    verify(exactly = 3) {
      harness.promise.reject(NativeGuidedModule.ERROR_INVALID_ARGUMENT, any<String>())
    }

    val unknownPromise = mockk<Promise>(relaxed = true)
    harness.controller.startFailure = NoSuchElementException("Reference missing")
    harness.module.startGuidedSession(
        mockReadableMap(arrays = mapOf("referenceIds" to mockReadableArray(listOf("ref_x")))),
        unknownPromise,
    )
    advanceUntilIdle()
    verify {
      unknownPromise.reject(
          NativeGuidedModule.ERROR_NOT_FOUND,
          "Reference missing",
          any<NoSuchElementException>(),
      )
    }

    val statePromise = mockk<Promise>(relaxed = true)
    harness.controller.startFailure = IllegalStateException("already active")
    harness.module.startGuidedSession(
        mockReadableMap(arrays = mapOf("referenceIds" to mockReadableArray(listOf("ref_1")))),
        statePromise,
    )
    harness.module.stopGuidedSession(mockReadableMap(), statePromise)
    advanceUntilIdle()
    verify(exactly = 1) {
      statePromise.reject(
          NativeGuidedModule.ERROR_STATE,
          "already active",
          any<IllegalStateException>(),
      )
    }
    verify(exactly = 1) {
      statePromise.reject(
          NativeGuidedModule.ERROR_STATE,
          "No guided session is active.",
          any<IllegalStateException>(),
      )
    }

    val updatePromise = mockk<Promise>(relaxed = true)
    coEvery { harness.repository.getReference("missing") } returns null
    harness.module.updateReference(
        mockReadableMap(strings = mapOf("referenceId" to "missing", "title" to "X")),
        updatePromise,
    )
    val configurePromise = mockk<Promise>(relaxed = true)
    harness.module.configureGuidedCapture(
        mockReadableMap(numbers = mapOf("captureThreshold" to 1.5)),
        configurePromise,
    )
    advanceUntilIdle()
    verify {
      updatePromise.reject(
          NativeGuidedModule.ERROR_NOT_FOUND,
          "Reference 'missing' was not found.",
          any<NoSuchElementException>(),
      )
    }
    verify {
      configurePromise.reject(
          NativeGuidedModule.ERROR_INVALID_ARGUMENT,
          any<String>(),
          any<Throwable>(),
      )
    }

    val preparedPromise = mockk<Promise>(relaxed = true)
    coEvery { harness.preparation.prepare("ref_1") } throws
        IllegalArgumentException("Reference 'ref_1' image is unavailable for analysis.")
    harness.module.prepareReferenceCutout("ref_1", preparedPromise)
    advanceUntilIdle()
    verify {
      preparedPromise.reject(
          NativeGuidedModule.ERROR_INVALID_ARGUMENT,
          "Reference 'ref_1' image is unavailable for analysis.",
          any<IllegalArgumentException>(),
      )
    }
    harness.module.invalidate()
  }

  @Test
  fun `deleting the active reference stops the live guided session`() = runTest {
    val controller = FakeController().apply { activeReferenceId = "ref_active" }
    val harness = harness(this, controller = controller)
    coEvery { harness.repository.deleteReference("ref_active") } returns true

    harness.module.deleteReference("ref_active", harness.promise)
    advanceUntilIdle()

    assertEquals(null to false, harness.controller.stopRequest)
    verify(exactly = 1) { harness.promise.resolve(true) }
    harness.module.invalidate()
  }

  @Test
  fun `import honors displayName override and falls back to URI segment`() = runTest {
    val harness = harness(this)
    val imported =
        reference("ref_imported").copy(sourceDisplayName = "Custom Name.webp")
    val map = mockk<WritableMap>()
    val requestSlot = slot<ImportGuidedReferenceStreamRequest>()
    val bytesSlot = slot<ByteArray>()
    coEvery {
      harness.repository.importReference(any<InputStream>(), capture(requestSlot))
    } answers {
      bytesSlot.captured = firstArg<InputStream>().readBytes()
      imported
    }
    every { harness.mapper.toWritableMap(imported) } returns map

    harness.module.importReference(
        mockReadableMap(
            strings =
                mapOf(
                    "sourceUri" to "content://picker/tree/42?mode=read",
                    "displayName" to " Custom Name.webp ",
                ),
        ),
        harness.promise,
    )
    advanceUntilIdle()
    assertEquals("Custom Name.webp", requestSlot.captured.sourceDisplayName)
    assertFalse(bytesSlot.captured.isEmpty())
    verify(exactly = 1) { harness.promise.resolve(map) }
    harness.module.invalidate()

    val fallbackController = FakeController()
    val fallbackHarness =
        harness(
            this,
            sourceOpener =
                GuidedReferenceSourceOpener {
                  OpenedGuidedReferenceSource(ByteArrayInputStream(byteArrayOf(7)))
                },
            controller = fallbackController,
        )
    val fallbackRequest = slot<ImportGuidedReferenceStreamRequest>()
    val fallbackMap = mockk<WritableMap>()
    coEvery {
      fallbackHarness.repository.importReference(any<InputStream>(), capture(fallbackRequest))
    } returns imported
    every { fallbackHarness.mapper.toWritableMap(imported) } returns fallbackMap
    fallbackHarness.module.importReference(
        mockReadableMap(strings = mapOf("sourceUri" to "content://picker/tree/42?mode=read")),
        fallbackHarness.promise,
    )
    advanceUntilIdle()
    assertEquals("42", fallbackRequest.captured.sourceDisplayName)
    verify(exactly = 1) { fallbackHarness.promise.resolve(fallbackMap) }
    fallbackHarness.module.invalidate()
  }

  @Test
  fun `lists sessions through the repository and mapper`() = runTest {
    val harness = harness(this)
    val stored = session(status = GuidedSessionStatus.COMPLETED)
    val array = mockk<WritableArray>()
    coEvery { harness.repository.listSessions() } returns listOf(stored)
    every { harness.mapper.toWritableSessionsArray(listOf(stored)) } returns array

    harness.module.listSessions(harness.promise)
    advanceUntilIdle()

    verify(exactly = 1) { harness.promise.resolve(array) }
    harness.module.invalidate()
  }

  @Test
  fun `picker rejects when no host activity is available`() = runTest {
    val harness = harness(this)
    every { harness.reactContext.currentActivity } returns null
    harness.module.pickReferenceImage(harness.promise)
    verify {
      harness.promise.reject(
          NativeGuidedModule.ERROR_STATE,
          "No active activity available to launch the image picker.",
      )
    }
    harness.module.invalidate()
  }

  private fun mockReadableMap(
      strings: Map<String, String> = emptyMap(),
      numbers: Map<String, Double> = emptyMap(),
      booleans: Map<String, Boolean> = emptyMap(),
      arrays: Map<String, ReadableArray> = emptyMap(),
  ): ReadableMap {
    val map = mockk<ReadableMap>()
    every { map.hasKey(any()) } answers {
      val key = firstArg<String>()
      strings.containsKey(key) ||
          numbers.containsKey(key) ||
          booleans.containsKey(key) ||
          arrays.containsKey(key)
    }
    every { map.isNull(any()) } returns false
    every { map.getType(any()) } answers {
      when (firstArg<String>()) {
        in strings -> ReadableType.String
        in numbers -> ReadableType.Number
        in booleans -> ReadableType.Boolean
        in arrays -> ReadableType.Array
        else -> ReadableType.Null
      }
    }
    every { map.getString(any()) } answers { strings[firstArg()] }
    every { map.getDouble(any()) } answers { numbers.getValue(firstArg()) }
    every { map.getBoolean(any()) } answers { booleans.getValue(firstArg()) }
    every { map.getArray(any()) } answers { arrays[firstArg()] }
    return map
  }

  private fun mockReadableArray(values: List<String>): ReadableArray {
    val array = mockk<ReadableArray>()
    every { array.size() } returns values.size
    every { array.isNull(any()) } returns false
    every { array.getType(any()) } returns ReadableType.String
    every { array.getString(any()) } answers { values[firstArg()] }
    return array
  }
}
