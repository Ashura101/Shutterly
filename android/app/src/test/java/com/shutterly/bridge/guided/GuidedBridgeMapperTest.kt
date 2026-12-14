package com.shutterly.bridge.guided

import com.facebook.react.bridge.WritableArray
import com.facebook.react.bridge.WritableMap
import com.shutterly.guided.AutoCaptureState
import com.shutterly.guided.DistanceCue
import com.shutterly.guided.GuidanceSnapshot
import com.shutterly.guided.GuidedCaptureOutcome
import com.shutterly.guided.GuidedRuntimeSettings
import com.shutterly.guided.GuidedSessionUpdateReason
import com.shutterly.guided.HorizontalCue
import com.shutterly.guided.VerticalCue
import com.shutterly.media.GuidedAttempt
import com.shutterly.media.GuidedReference
import com.shutterly.media.GuidedSession
import com.shutterly.media.GuidedSessionStatus
import com.shutterly.media.NormalizedLandmark
import com.shutterly.media.NormalizedRect
import com.shutterly.media.ReferenceAnalysisState
import com.shutterly.media.ReferenceSignature
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertSame
import org.junit.Test

class GuidedBridgeMapperTest {

  private fun mapper(
      map: WritableMap = mockk(relaxed = true),
      array: WritableArray = mockk(relaxed = true),
      clockMs: () -> Long = { 42_000L },
  ): GuidedBridgeMapper =
      GuidedBridgeMapper(mapFactory = { map }, arrayFactory = { array }, clockMs = clockMs)

  @Test
  fun `maps reference with signature summary and tags array`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = mapper(map, array)
    val reference =
        GuidedReference(
            id = "ref_1",
            title = "Studio",
            imageUri = "file:///managed/ref_1/source.jpg",
            thumbnailUri = "file:///managed/ref_1/thumb.jpg",
            widthPx = 4032,
            heightPx = 3024,
            aspectRatio = 4f / 3f,
            sourceDisplayName = "IMG_1.jpg",
            sourceUri = "content://media/1",
            tags = listOf("portrait", "studio"),
            analysisState = ReferenceAnalysisState.READY,
            signature =
                ReferenceSignature(
                    landmarks = listOf(NormalizedLandmark(0.5f, 0.4f, visibility = 0.9f)),
                    faceBounds = NormalizedRect(0.4f, 0.1f, 0.6f, 0.3f),
                    bodyBounds = NormalizedRect(0.3f, 0.05f, 0.7f, 0.95f),
                    personMaskUri = "file:///managed/ref_1/person_mask.png",
                    confidence = 0.88f,
                ),
            createdAtMs = 1000L,
            updatedAtMs = 2000L,
        )

    assertSame(map, mapper.toWritableMap(reference))
    verify {
      map.putString("id", "ref_1")
      map.putString("title", "Studio")
      map.putString("imageUri", "file:///managed/ref_1/source.jpg")
      map.putString("thumbnailUri", "file:///managed/ref_1/thumb.jpg")
      map.putInt("widthPx", 4032)
      map.putInt("heightPx", 3024)
      map.putDouble("aspectRatio", (4f / 3f).toDouble())
      map.putString("sourceDisplayName", "IMG_1.jpg")
      map.putString("sourceUri", "content://media/1")
      map.putString("analysisState", "READY")
      map.putInt("schemaVersion", 1)
      map.putInt("landmarkCount", 1)
      map.putDouble("confidence", 0.88f.toDouble())
      map.putString("personMaskUri", "file:///managed/ref_1/person_mask.png")
      map.putDouble("left", 0.4f.toDouble())
      map.putDouble("top", 0.1f.toDouble())
      map.putDouble("right", 0.6f.toDouble())
      map.putDouble("bottom", 0.3f.toDouble())
      map.putDouble("createdAtMs", 1000.0)
      map.putDouble("updatedAtMs", 2000.0)
      map.putArray("tags", array)
      map.putMap("signature", map)
    }
    verify {
      array.pushString("portrait")
      array.pushString("studio")
    }

    assertSame(array, mapper.toWritableArray(listOf(reference)))
    verify(exactly = 1) { array.pushMap(map) }
  }

  @Test
  fun `maps session, attempts, and attempts array`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = mapper(map, array)
    val attempt =
        GuidedAttempt(
            attemptId = "attempt_1",
            mediaUri = "content://media/1",
            capturedAtMs = 5000L,
            matchScore = 0.91f,
            autoCaptured = true,
            lensFacing = GuidedAttempt.LENS_FACING_FRONT,
            referenceId = "ref_1",
        )
    val session =
        GuidedSession(
            id = "session_1",
            title = "Shoot",
            referenceIds = listOf("ref_1", "ref_2"),
            activeReferenceId = "ref_2",
            attempts = listOf(attempt),
            status = GuidedSessionStatus.COMPLETED,
            startedAtMs = 100L,
            updatedAtMs = 200L,
            completedAtMs = 300L,
        )

    assertSame(map, mapper.toWritableMap(attempt))
    verify {
      map.putString("attemptId", "attempt_1")
      map.putString("mediaUri", "content://media/1")
      map.putDouble("capturedAtMs", 5000.0)
      map.putDouble("matchScore", 0.91f.toDouble())
      map.putBoolean("autoCaptured", true)
      map.putString("lensFacing", "FRONT")
      map.putString("referenceId", "ref_1")
    }

    assertSame(map, mapper.toWritableMap(session))
    verify {
      map.putString("id", "session_1")
      map.putString("title", "Shoot")
      map.putString("activeReferenceId", "ref_2")
      map.putString("status", "COMPLETED")
      map.putDouble("startedAtMs", 100.0)
      map.putDouble("updatedAtMs", 200.0)
      map.putDouble("completedAtMs", 300.0)
      map.putArray("referenceIds", any())
      map.putArray("attempts", array)
    }
    verify {
      array.pushString("ref_1")
      array.pushString("ref_2")
    }

    val attemptsMap = mockk<WritableMap>(relaxed = true)
    val attemptsArray = mockk<WritableArray>(relaxed = true)
    val attemptsMapper = mapper(attemptsMap, attemptsArray)
    assertSame(attemptsArray, attemptsMapper.toWritableAttemptsArray(listOf(attempt)))
    verify(exactly = 1) { attemptsArray.pushMap(attemptsMap) }

    val sessionsArray = mockk<WritableArray>(relaxed = true)
    val sessionsMapper = mapper(map, sessionsArray)
    assertSame(sessionsArray, sessionsMapper.toWritableSessionsArray(listOf(session)))
    verify(exactly = 2) { sessionsArray.pushMap(map) }
  }

  @Test
  fun `maps guidance snapshot, capture outcome, session update, and settings`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = mapper(map, array)

    val snapshot =
        GuidanceSnapshot(
            timestampMs = 1234L,
            overallScore = 0.86f,
            confidence = 0.77f,
            distanceCue = DistanceCue.MOVE_CLOSER,
            horizontalCue = HorizontalCue.MOVE_LEFT,
            verticalCue = VerticalCue.MOVE_DOWN,
            poseCorrectionHint = "Raise your left arm",
            countdownSeconds = 2,
            autoCaptureState = AutoCaptureState.COUNTDOWN,
        )
    assertSame(map, mapper.toWritableMap(snapshot, "session_1", "ref_1"))
    verify {
      map.putString("sessionId", "session_1")
      map.putString("referenceId", "ref_1")
      map.putDouble("timestampMs", 1234.0)
      map.putDouble("overallScore", 0.86f.toDouble())
      map.putDouble("confidence", 0.77f.toDouble())
      map.putString("distanceCue", "MOVE_CLOSER")
      map.putString("horizontalCue", "MOVE_LEFT")
      map.putString("verticalCue", "MOVE_DOWN")
      map.putString("poseCorrectionHint", "Raise your left arm")
      map.putInt("countdownSeconds", 2)
      map.putString("autoCaptureState", "COUNTDOWN")
    }

    val captureMap = mockk<WritableMap>(relaxed = true)
    val captureMapper = mapper(captureMap, mockk(relaxed = true), clockMs = { 9001L })
    val outcome =
        GuidedCaptureOutcome(
            automatic = true,
            success = true,
            matchScore = 0.93f,
            capturedAtMs = 9000L,
            mediaUri = "content://media/9",
            lensFacing = "BACK",
        )
    assertSame(captureMap, captureMapper.toWritableMap(outcome, "session_1", "attempt_1"))
    verify {
      captureMap.putString("sessionId", "session_1")
      captureMap.putString("attemptId", "attempt_1")
      captureMap.putBoolean("automatic", true)
      captureMap.putBoolean("success", true)
      captureMap.putDouble("matchScore", 0.93f.toDouble())
      captureMap.putDouble("capturedAtMs", 9000.0)
      captureMap.putString("mediaUri", "content://media/9")
      captureMap.putString("lensFacing", "BACK")
      captureMap.putDouble("timestampMs", 9001.0)
    }

    val failureMap = mockk<WritableMap>(relaxed = true)
    val failureMapper = mapper(failureMap, mockk(relaxed = true), clockMs = { 100L })
    failureMapper.toWritableMap(
        GuidedCaptureOutcome(
            automatic = false,
            success = false,
            matchScore = null,
            capturedAtMs = 50L,
            errorMessage = "shutter busy",
        ),
        null,
        null,
    )
    verify {
      failureMap.putBoolean("automatic", false)
      failureMap.putBoolean("success", false)
      failureMap.putString("errorMessage", "shutter busy")
      failureMap.putDouble("timestampMs", 100.0)
    }
    verify(exactly = 0) { failureMap.putString("sessionId", any()) }
    verify(exactly = 0) { failureMap.putString("attemptId", any()) }
    verify(exactly = 0) { failureMap.putString("mediaUri", any()) }

    val eventMap = mockk<WritableMap>(relaxed = true)
    val eventMapper =
        GuidedBridgeMapper(
            mapFactory = { eventMap },
            arrayFactory = { mockk<WritableArray>(relaxed = true) },
            clockMs = { 55L },
        )
    val session =
        GuidedSession(
            id = "session_1",
            title = "Shoot",
            referenceIds = listOf("ref_1"),
            activeReferenceId = "ref_1",
            status = GuidedSessionStatus.ACTIVE,
            startedAtMs = 1L,
            updatedAtMs = 2L,
        )
    assertSame(
        eventMap,
        eventMapper.toWritableMap(session, GuidedSessionUpdateReason.ATTEMPT_RECORDED),
    )
    verify {
      eventMap.putMap("session", any())
      eventMap.putString("reason", "ATTEMPT_RECORDED")
      eventMap.putDouble("timestampMs", 55.0)
    }

    val settingsMap = mockk<WritableMap>(relaxed = true)
    val settingsMapper = mapper(settingsMap, mockk(relaxed = true))
    val settings =
        GuidedRuntimeSettings(
            autoCaptureEnabled = false,
            captureThreshold = 0.8f,
            captureExitThreshold = 0.6f,
            stabilityHoldMs = 500L,
            countdownMs = 750L,
            cooldownMs = 2000L,
            minPoseConfidence = 0.4f,
            smoothingAlpha = 0.3f,
            cueHysteresisRatio = 0.7f,
            horizontalTolerance = 0.1f,
            verticalTolerance = 0.11f,
            scaleTolerance = 0.2f,
        )
    assertSame(settingsMap, settingsMapper.toWritableMap(settings))
    verify {
      settingsMap.putBoolean("autoCaptureEnabled", false)
      settingsMap.putDouble("captureThreshold", 0.8f.toDouble())
      settingsMap.putDouble("captureExitThreshold", 0.6f.toDouble())
      settingsMap.putDouble("stabilityHoldMs", 500.0)
      settingsMap.putDouble("countdownMs", 750.0)
      settingsMap.putDouble("cooldownMs", 2000.0)
      settingsMap.putDouble("minPoseConfidence", 0.4f.toDouble())
      settingsMap.putDouble("smoothingAlpha", 0.3f.toDouble())
      settingsMap.putDouble("cueHysteresisRatio", 0.7f.toDouble())
      settingsMap.putDouble("horizontalTolerance", 0.1f.toDouble())
      settingsMap.putDouble("verticalTolerance", 0.11f.toDouble())
      settingsMap.putDouble("scaleTolerance", 0.2f.toDouble())
    }
  }
}
