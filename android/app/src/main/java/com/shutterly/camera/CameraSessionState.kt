package com.shutterly.camera

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Structured error codes emitted by the native camera engine. */
enum class CameraErrorCode {
  PERMISSION_DENIED,
  CAMERA_IN_USE,
  MAX_CAMERAS_IN_USE,
  CAMERA_DISABLED,
  STREAM_CONFIGURATION,
  RECOVERABLE_ERROR,
  FATAL_HARDWARE_ERROR,
  RECOVERY_EXHAUSTED,
  UNSUPPORTED_OPERATION,
}

/**
 * Lifecycle state machine for [CameraSessionManager]. All hardware session transitions move
 * through these states under lock.
 */
sealed class CameraSessionState(val stateName: String) {
  data object Idle : CameraSessionState("IDLE")

  data class Opening(
      val cameraId: String?,
      val lensFacing: String,
  ) : CameraSessionState("OPENING")

  data class Previewing(
      val cameraId: String,
      val lensFacing: String,
  ) : CameraSessionState("PREVIEWING")

  data class Capturing(
      val cameraId: String,
      val lensFacing: String,
  ) : CameraSessionState("CAPTURING")

  data class Recording(
      val cameraId: String,
      val lensFacing: String,
      val isPaused: Boolean = false,
  ) : CameraSessionState("RECORDING")

  data class Recovering(
      val cameraId: String?,
      val lensFacing: String?,
      val reason: String,
      val attempt: Int,
  ) : CameraSessionState("RECOVERING")

  data class Error(
      val code: CameraErrorCode,
      val message: String,
      val recoverable: Boolean,
      val cameraId: String? = null,
  ) : CameraSessionState("ERROR")
}

/**
 * Thread-safe state machine enforcing valid [CameraSessionState] transitions and broadcasting
 * updates via [state].
 */
class CameraSessionStateMachine(
    initialState: CameraSessionState = CameraSessionState.Idle,
    private val onStateChanged: ((CameraSessionState) -> Unit)? = null,
) {
  private val lock = Any()
  private val _state = MutableStateFlow(initialState)
  val state: StateFlow<CameraSessionState> = _state.asStateFlow()

  val current: CameraSessionState
    get() = _state.value

  /**
   * Transitions to [next] if valid from the current state, throwing [IllegalStateException]
   * otherwise.
   */
  fun transitionTo(next: CameraSessionState): CameraSessionState {
    val changed: Boolean
    synchronized(lock) {
      val currentState = _state.value
      check(isValidTransition(currentState, next)) {
        "Invalid CameraSessionState transition: ${currentState.stateName} -> ${next.stateName}"
      }
      changed = currentState != next
      _state.value = next
    }
    if (changed) {
      onStateChanged?.invoke(next)
    }
    return next
  }

  /**
   * Attempts to transition to [next], returning `true` if the transition succeeded or `false` if
   * rejected by transition rules.
   */
  fun tryTransitionTo(next: CameraSessionState): Boolean {
    val changed: Boolean
    synchronized(lock) {
      val currentState = _state.value
      if (!isValidTransition(currentState, next)) {
        return false
      }
      changed = currentState != next
      _state.value = next
    }
    if (changed) {
      onStateChanged?.invoke(next)
    }
    return true
  }

  /** Resets the state machine unconditionally to [CameraSessionState.Idle]. */
  fun resetToIdle(): CameraSessionState {
    val changed: Boolean
    synchronized(lock) {
      changed = _state.value != CameraSessionState.Idle
      _state.value = CameraSessionState.Idle
    }
    if (changed) {
      onStateChanged?.invoke(CameraSessionState.Idle)
    }
    return CameraSessionState.Idle
  }

  companion object {
    /** Validates permitted edges in the camera session lifecycle graph. */
    fun isValidTransition(from: CameraSessionState, to: CameraSessionState): Boolean {
      if (to is CameraSessionState.Idle) {
        return true
      }
      return when (from) {
        is CameraSessionState.Idle ->
            to is CameraSessionState.Opening || to is CameraSessionState.Error
        is CameraSessionState.Opening ->
            to is CameraSessionState.Opening ||
                to is CameraSessionState.Previewing ||
                to is CameraSessionState.Recovering ||
                to is CameraSessionState.Error
        is CameraSessionState.Previewing ->
            to is CameraSessionState.Opening ||
                to is CameraSessionState.Previewing ||
                to is CameraSessionState.Capturing ||
                to is CameraSessionState.Recording ||
                to is CameraSessionState.Recovering ||
                to is CameraSessionState.Error
        is CameraSessionState.Capturing ->
            to is CameraSessionState.Previewing ||
                to is CameraSessionState.Opening ||
                to is CameraSessionState.Recovering ||
                to is CameraSessionState.Error
        is CameraSessionState.Recording ->
            to is CameraSessionState.Recording ||
                to is CameraSessionState.Previewing ||
                to is CameraSessionState.Recovering ||
                to is CameraSessionState.Error
        is CameraSessionState.Recovering ->
            to is CameraSessionState.Recovering ||
                to is CameraSessionState.Opening ||
                to is CameraSessionState.Previewing ||
                to is CameraSessionState.Error
        is CameraSessionState.Error ->
            to is CameraSessionState.Opening ||
                to is CameraSessionState.Recovering ||
                to is CameraSessionState.Error
      }
    }
  }
}
