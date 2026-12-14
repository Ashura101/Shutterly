package com.shutterly.bridge.guided

import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.WritableArray
import com.facebook.react.bridge.WritableMap
import com.shutterly.guided.GuidanceSnapshot
import com.shutterly.guided.GuidedCaptureOutcome
import com.shutterly.guided.GuidedRuntimeSettings
import com.shutterly.guided.GuidedSessionUpdateReason
import com.shutterly.media.GuidedAttempt
import com.shutterly.media.GuidedReference
import com.shutterly.media.GuidedSession
import com.shutterly.media.NormalizedRect
import com.shutterly.media.ReferenceSignature

/** Maps guided domain/storage models into compact React Native [WritableMap] bridge payloads. */
class GuidedBridgeMapper(
    private val mapFactory: () -> WritableMap = { Arguments.createMap() },
    private val arrayFactory: () -> WritableArray = { Arguments.createArray() },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {

  fun toWritableArray(references: List<GuidedReference>): WritableArray {
    val array = arrayFactory()
    references.forEach { reference -> array.pushMap(toWritableMap(reference)) }
    return array
  }

  fun toWritableAttemptsArray(attempts: List<GuidedAttempt>): WritableArray {
    val array = arrayFactory()
    attempts.forEach { attempt -> array.pushMap(toWritableMap(attempt)) }
    return array
  }

  fun toWritableSessionsArray(sessions: List<GuidedSession>): WritableArray {
    val array = arrayFactory()
    sessions.forEach { session -> array.pushMap(toWritableMap(session)) }
    return array
  }

  fun toWritableMap(reference: GuidedReference): WritableMap {
    val map = mapFactory()
    map.putString("id", reference.id)
    map.putString("title", reference.title)
    map.putString("imageUri", reference.imageUri)
    reference.thumbnailUri?.let { map.putString("thumbnailUri", it) }
    map.putInt("widthPx", reference.widthPx)
    map.putInt("heightPx", reference.heightPx)
    map.putDouble("aspectRatio", reference.aspectRatio.toDouble())
    reference.sourceDisplayName?.let { map.putString("sourceDisplayName", it) }
    reference.sourceUri?.let { map.putString("sourceUri", it) }
    val tags = arrayFactory()
    reference.tags.forEach { tag -> tags.pushString(tag) }
    map.putArray("tags", tags)
    map.putString("analysisState", reference.analysisState.name)
    reference.signature?.let { map.putMap("signature", toWritableMap(it)) }
    map.putDouble("createdAtMs", reference.createdAtMs.toDouble())
    map.putDouble("updatedAtMs", reference.updatedAtMs.toDouble())
    return map
  }

  fun toWritableMap(attempt: GuidedAttempt): WritableMap {
    val map = mapFactory()
    map.putString("attemptId", attempt.attemptId)
    map.putString("mediaUri", attempt.mediaUri)
    map.putDouble("capturedAtMs", attempt.capturedAtMs.toDouble())
    attempt.matchScore?.let { map.putDouble("matchScore", it.toDouble()) }
    map.putBoolean("autoCaptured", attempt.autoCaptured)
    map.putString("lensFacing", attempt.lensFacing)
    attempt.referenceId?.let { map.putString("referenceId", it) }
    return map
  }

  fun toWritableMap(session: GuidedSession): WritableMap {
    val map = mapFactory()
    map.putString("id", session.id)
    map.putString("title", session.title)
    val referenceIds = arrayFactory()
    session.referenceIds.forEach { id -> referenceIds.pushString(id) }
    map.putArray("referenceIds", referenceIds)
    session.activeReferenceId?.let { map.putString("activeReferenceId", it) }
    map.putArray("attempts", toWritableAttemptsArray(session.attempts))
    map.putString("status", session.status.name)
    map.putDouble("startedAtMs", session.startedAtMs.toDouble())
    map.putDouble("updatedAtMs", session.updatedAtMs.toDouble())
    session.completedAtMs?.let { map.putDouble("completedAtMs", it.toDouble()) }
    return map
  }

  fun toWritableMap(
      snapshot: GuidanceSnapshot,
      sessionId: String,
      referenceId: String,
  ): WritableMap {
    val map = mapFactory()
    map.putString("sessionId", sessionId)
    map.putString("referenceId", referenceId)
    map.putDouble("timestampMs", snapshot.timestampMs.toDouble())
    map.putDouble("overallScore", snapshot.overallScore.toDouble())
    map.putDouble("confidence", snapshot.confidence.toDouble())
    map.putString("distanceCue", snapshot.distanceCue.name)
    map.putString("horizontalCue", snapshot.horizontalCue.name)
    map.putString("verticalCue", snapshot.verticalCue.name)
    snapshot.poseCorrectionHint?.let { map.putString("poseCorrectionHint", it) }
    snapshot.countdownSeconds?.let { map.putInt("countdownSeconds", it) }
    map.putString("autoCaptureState", snapshot.autoCaptureState.name)
    return map
  }

  fun toWritableMap(
      outcome: GuidedCaptureOutcome,
      sessionId: String?,
      attemptId: String?,
  ): WritableMap {
    val map = mapFactory()
    sessionId?.let { map.putString("sessionId", it) }
    attemptId?.let { map.putString("attemptId", it) }
    map.putBoolean("automatic", outcome.automatic)
    map.putBoolean("success", outcome.success)
    outcome.matchScore?.let { map.putDouble("matchScore", it.toDouble()) }
    outcome.capturedAtMs?.let { map.putDouble("capturedAtMs", it.toDouble()) }
    outcome.mediaUri?.let { map.putString("mediaUri", it) }
    outcome.lensFacing?.let { map.putString("lensFacing", it) }
    outcome.errorMessage?.let { map.putString("errorMessage", it) }
    map.putDouble("timestampMs", clockMs().toDouble())
    return map
  }

  fun toWritableMap(
      session: GuidedSession,
      reason: GuidedSessionUpdateReason,
  ): WritableMap {
    val map = mapFactory()
    map.putMap("session", toWritableMap(session))
    map.putString("reason", reason.name)
    map.putDouble("timestampMs", clockMs().toDouble())
    return map
  }

  fun toWritableMap(settings: GuidedRuntimeSettings): WritableMap {
    val map = mapFactory()
    map.putBoolean("autoCaptureEnabled", settings.autoCaptureEnabled)
    map.putDouble("captureThreshold", settings.captureThreshold.toDouble())
    map.putDouble("captureExitThreshold", settings.captureExitThreshold.toDouble())
    map.putDouble("stabilityHoldMs", settings.stabilityHoldMs.toDouble())
    map.putDouble("countdownMs", settings.countdownMs.toDouble())
    map.putDouble("cooldownMs", settings.cooldownMs.toDouble())
    map.putDouble("minPoseConfidence", settings.minPoseConfidence.toDouble())
    map.putDouble("smoothingAlpha", settings.smoothingAlpha.toDouble())
    map.putDouble("cueHysteresisRatio", settings.cueHysteresisRatio.toDouble())
    map.putDouble("horizontalTolerance", settings.horizontalTolerance.toDouble())
    map.putDouble("verticalTolerance", settings.verticalTolerance.toDouble())
    map.putDouble("scaleTolerance", settings.scaleTolerance.toDouble())
    return map
  }

  private fun toWritableMap(signature: ReferenceSignature): WritableMap {
    val map = mapFactory()
    map.putInt("schemaVersion", signature.schemaVersion)
    map.putDouble("confidence", signature.confidence.toDouble())
    map.putInt("landmarkCount", signature.landmarks.size)
    signature.personMaskUri?.let { map.putString("personMaskUri", it) }
    signature.faceBounds?.let { map.putMap("faceBounds", toWritableMap(it)) }
    signature.bodyBounds?.let { map.putMap("bodyBounds", toWritableMap(it)) }
    return map
  }

  private fun toWritableMap(rect: NormalizedRect): WritableMap {
    val map = mapFactory()
    map.putDouble("left", rect.left.toDouble())
    map.putDouble("top", rect.top.toDouble())
    map.putDouble("right", rect.right.toDouble())
    map.putDouble("bottom", rect.bottom.toDouble())
    return map
  }
}
