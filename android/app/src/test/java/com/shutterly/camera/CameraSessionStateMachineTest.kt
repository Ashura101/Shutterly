package com.shutterly.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraSessionStateMachineTest {

  @Test
  fun `valid lifecycle transitions advance state cleanly`() {
    val machine = CameraSessionStateMachine()
    assertEquals(CameraSessionState.Idle, machine.current)

    machine.transitionTo(CameraSessionState.Opening(cameraId = "0", lensFacing = "BACK"))
    assertEquals("OPENING", machine.current.stateName)

    machine.transitionTo(CameraSessionState.Previewing(cameraId = "0", lensFacing = "BACK"))
    assertEquals("PREVIEWING", machine.current.stateName)

    machine.transitionTo(CameraSessionState.Capturing(cameraId = "0", lensFacing = "BACK"))
    assertEquals("CAPTURING", machine.current.stateName)

    machine.transitionTo(CameraSessionState.Previewing(cameraId = "0", lensFacing = "BACK"))
    machine.transitionTo(
        CameraSessionState.Recording(cameraId = "0", lensFacing = "BACK", isPaused = false),
    )
    assertEquals("RECORDING", machine.current.stateName)

    machine.transitionTo(
        CameraSessionState.Recording(cameraId = "0", lensFacing = "BACK", isPaused = true),
    )
    machine.transitionTo(CameraSessionState.Previewing(cameraId = "0", lensFacing = "BACK"))
    machine.transitionTo(CameraSessionState.Idle)
    assertEquals(CameraSessionState.Idle, machine.current)
  }

  @Test
  fun `invalid transitions are rejected by tryTransitionTo and throw in transitionTo`() {
    val machine = CameraSessionStateMachine()
    assertFalse(
        machine.tryTransitionTo(CameraSessionState.Capturing(cameraId = "0", lensFacing = "BACK")),
    )
    assertEquals(CameraSessionState.Idle, machine.current)

    assertFalse(
        machine.tryTransitionTo(
            CameraSessionState.Recording(cameraId = "0", lensFacing = "BACK"),
        ),
    )

    var threw = false
    try {
      machine.transitionTo(CameraSessionState.Previewing(cameraId = "0", lensFacing = "BACK"))
    } catch (_: IllegalStateException) {
      threw = true
    }
    assertTrue(threw)
  }

  @Test
  fun `recovery and error transitions support resetToIdle from any state`() {
    val machine = CameraSessionStateMachine()
    machine.transitionTo(CameraSessionState.Opening("0", "BACK"))
    machine.transitionTo(
        CameraSessionState.Recovering("0", "BACK", reason = "CAMERA_IN_USE", attempt = 1),
    )
    machine.transitionTo(
        CameraSessionState.Error(
            code = CameraErrorCode.RECOVERY_EXHAUSTED,
            message = "Exhausted",
            recoverable = false,
            cameraId = "0",
        ),
    )
    assertEquals("ERROR", machine.current.stateName)

    machine.resetToIdle()
    assertEquals(CameraSessionState.Idle, machine.current)
  }
}
