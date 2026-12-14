package com.shutterly.guided

import com.shutterly.media.GuidedSession

/** Request to start (or resume) a guided capture session. */
data class GuidedStartSessionRequest(
    /** When set, resumes this existing ACTIVE session instead of creating a new one. */
    val sessionId: String? = null,
    val referenceIds: List<String> = emptyList(),
    val title: String? = null,
    val activeReferenceId: String? = null,
    /** Guided frame-stream analysis rate cap; defaults to [DEFAULT_TARGET_FPS]. */
    val targetFps: Int? = null,
) {
  companion object {
    const val DEFAULT_TARGET_FPS = 20
    const val MIN_TARGET_FPS = 1
    const val MAX_TARGET_FPS = 60
  }
}

/** Reason attached to throttled session lifecycle events emitted to the bridge. */
enum class GuidedSessionUpdateReason {
  SESSION_STARTED,
  SESSION_STOPPED,
  REFERENCE_SELECTED,
  ATTEMPT_RECORDED,
}

/** Native listener for compact guidance/capture/session events (no pixel data crosses here). */
interface GuidedSessionListener {
  fun onGuidanceUpdated(sessionId: String, referenceId: String, snapshot: GuidanceSnapshot)

  fun onGuidedCaptureCompleted(
      sessionId: String?,
      attemptId: String?,
      outcome: GuidedCaptureOutcome,
  )

  fun onGuidedSessionUpdated(session: GuidedSession, reason: GuidedSessionUpdateReason)
}

/**
 * Session/engine lifecycle facade consumed by the bridge. Implementations own the native frame
 * stream attachment, guidance engine swaps, auto-capture controller, and attempt persistence.
 */
interface GuidedSessionController {
  var listener: GuidedSessionListener?

  val activeSessionId: String?
  val activeReferenceId: String?

  fun getCaptureSettings(): GuidedRuntimeSettings

  suspend fun startSession(request: GuidedStartSessionRequest): GuidedSession

  suspend fun stopSession(sessionId: String? = null, complete: Boolean = true): GuidedSession?

  suspend fun selectActiveReference(sessionId: String, referenceId: String): GuidedSession

  suspend fun configure(patch: GuidedRuntimeSettingsPatch): GuidedRuntimeSettings

  fun triggerManualCapture(): Boolean

  fun close()
}
