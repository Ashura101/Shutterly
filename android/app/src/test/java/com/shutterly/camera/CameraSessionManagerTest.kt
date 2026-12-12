package com.shutterly.camera

import android.content.Context
import androidx.camera.core.Preview
import androidx.lifecycle.LifecycleOwner
import com.shutterly.camera.capabilities.CameraCapabilityMatrixSnapshot
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CameraSessionManagerTest {

  @Test
  fun `rapid camera switches coalesce to latest request and detach previous state observer`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = FakeCameraSessionBackend()
        val manager = createManager(backend, dispatcher)
        val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

        val first = async { manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK") }
        val second =
            async { manager.startPreview(lifecycleOwner, cameraId = "1", lensFacing = "FRONT") }
        val third = async { manager.startPreview(lifecycleOwner, cameraId = "2", lensFacing = "BACK") }

        advanceUntilIdle()
        first.await()
        second.await()
        val finalStatus = third.await()

        assertEquals(1, backend.bindCalls.size)
        assertEquals("2", backend.bindCalls.single().cameraId)
        assertTrue(finalStatus.isPreviewActive)
        assertEquals("2", finalStatus.activeCameraId)
        assertEquals("PREVIEWING", finalStatus.sessionState)
        assertEquals(1, backend.activeSessions.last().observerAttachCount)
      }

  @Test
  fun `recoverable CameraState error transitions through Recovering to Previewing`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher, recoveryDelaysMs = listOf(10L, 20L))
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()
    assertTrue(manager.sessionState.value is CameraSessionState.Previewing)

    val initialSession = backend.activeSessions.single()
    initialSession.emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = false,
            errorCode = CameraErrorCode.CAMERA_IN_USE,
            errorMessage = "In use",
            isRecoverableError = true,
        ),
    )

    val recovering = manager.sessionState.value
    assertTrue(recovering is CameraSessionState.Recovering)
    assertEquals(1, (recovering as CameraSessionState.Recovering).attempt)

    advanceUntilIdle()
    assertEquals(2, backend.bindCalls.size)
    assertEquals(1, initialSession.observerDetachCount)
    assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
  }

  @Test
  fun `critical CameraState error and exhausted recovery move to Error state`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher, recoveryDelaysMs = listOf(10L))
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()

    // Non-recoverable fatal error goes straight to Error without rebinding
    backend.activeSessions.last().emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = true,
            errorCode = CameraErrorCode.FATAL_HARDWARE_ERROR,
            errorMessage = "Hardware fault",
            isRecoverableError = false,
        ),
    )
    advanceUntilIdle()

    val fatalError = manager.sessionState.value as CameraSessionState.Error
    assertEquals(CameraErrorCode.FATAL_HARDWARE_ERROR, fatalError.code)
    assertFalse(fatalError.recoverable)
    assertEquals(1, backend.bindCalls.size)

    // Restart and test exhausted recoverable retries
    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()
    backend.failNextBinds = 2
    backend.activeSessions.last().emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = false,
            errorCode = CameraErrorCode.CAMERA_IN_USE,
            errorMessage = "Busy",
            isRecoverableError = true,
        ),
    )
    advanceUntilIdle()

    val exhausted = manager.sessionState.value as CameraSessionState.Error
    assertEquals(CameraErrorCode.RECOVERY_EXHAUSTED, exhausted.code)
    assertFalse(exhausted.recoverable)
  }

  @Test
  fun `background stop pauses recovery and foreground resume restores preview`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher, recoveryDelaysMs = listOf(10L, 20L))
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()
    assertEquals(1, backend.bindCalls.size)

    // Move to background and report recoverable preemption while backgrounded
    backend.isStarted = false
    backend.lifecycleCallbacks!!.onBackgroundStopped()
    backend.activeSessions.last().emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = true,
            errorCode = CameraErrorCode.CAMERA_IN_USE,
            errorMessage = "Preempted in background",
            isRecoverableError = true,
        ),
    )
    advanceUntilIdle()

    // Must not attempt rebind while in background
    assertEquals(1, backend.bindCalls.size)
    assertTrue(manager.sessionState.value is CameraSessionState.Recovering)

    // Return to foreground -> triggers automatic recovery rebind
    backend.isStarted = true
    backend.lifecycleCallbacks!!.onForegroundStarted(isResumed = true)
    advanceUntilIdle()

    assertEquals(2, backend.bindCalls.size)
    assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
  }

  @Test
  fun `stopPreview cancels recovery and transitions to Idle`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher, recoveryDelaysMs = listOf(500L))
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()

    backend.activeSessions.last().emitState(
        CameraHardwareStateEvent(
            isOpen = false,
            isClosed = false,
            errorCode = CameraErrorCode.RECOVERABLE_ERROR,
            errorMessage = "Transient",
            isRecoverableError = true,
        ),
    )
    assertTrue(manager.sessionState.value is CameraSessionState.Recovering)

    val stoppedStatus = manager.stopPreview()
    advanceUntilIdle()

    assertEquals(CameraSessionState.Idle, manager.sessionState.value)
    assertFalse(stoppedStatus.isPreviewActive)
    assertEquals("IDLE", stoppedStatus.sessionState)
    assertEquals(1, backend.bindCalls.size)
    assertTrue(backend.unbindCount >= 1)
  }

  @Test
  fun `captureSmokeJpeg transitions Capturing to Previewing and returns metadata`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val backend = FakeCameraSessionBackend()
    val manager = createManager(backend, dispatcher)
    val lifecycleOwner = mockk<LifecycleOwner>(relaxed = true)

    manager.startPreview(lifecycleOwner, cameraId = "0", lensFacing = "BACK")
    advanceUntilIdle()

    val result = manager.captureSmokeJpeg()
    assertEquals("0", result.cameraId)
    assertEquals(4080, result.width)
    assertEquals(3060, result.height)
    assertTrue(manager.sessionState.value is CameraSessionState.Previewing)
  }

  private fun createManager(
      backend: FakeCameraSessionBackend,
      dispatcher: kotlinx.coroutines.test.TestDispatcher,
      recoveryDelaysMs: List<Long> = listOf(10L, 20L, 30L),
  ): CameraSessionManager {
    val appContext = mockk<Context>(relaxed = true)
    val cacheDir = File(System.getProperty("java.io.tmpdir"), "shutterly_test_cache")
    io.mockk.every { appContext.cacheDir } returns cacheDir
    return CameraSessionManager(
        appContext = appContext,
        backend = backend,
        permissionChecker = { true },
        mainDispatcher = dispatcher,
        defaultDispatcher = dispatcher,
        recoveryDelaysMs = recoveryDelaysMs,
    )
  }

  private class FakeCameraSessionBackend : CameraSessionBackend {
    data class BindCall(val cameraId: String?, val lensFacing: String, val aspectRatio: String)

    val bindCalls = mutableListOf<BindCall>()
    val activeSessions = mutableListOf<FakeBoundSession>()
    var unbindCount = 0
    var failNextBinds = 0
    var isStarted = true
    var lifecycleCallbacks: SessionLifecycleCallbacks? = null

    override suspend fun inspectCapabilities(): CameraCapabilityMatrixSnapshot =
        CameraCapabilityMatrixSnapshot(
            generatedAtMs = 1L,
            deviceManufacturer = "samsung",
            deviceModel = "SM-S931B",
            sdkInt = 36,
            logicalCameraIdCount = 1,
            totalEnumeratedCameraCount = 1,
            cameraXAvailable = true,
            cameraXExtensionsAvailable = true,
            cameraXError = null,
            cameras = emptyList(),
        )

    override suspend fun bindSession(
        lifecycleOwner: LifecycleOwner,
        cameraId: String?,
        lensFacing: String,
        aspectRatio: String,
        surfaceProvider: Preview.SurfaceProvider?,
    ): BoundCameraSession {
      if (failNextBinds > 0) {
        failNextBinds -= 1
        throw IllegalStateException("Simulated bind failure")
      }
      bindCalls.add(BindCall(cameraId, lensFacing, aspectRatio))
      val session = FakeBoundSession(resolvedCameraId = cameraId ?: if (lensFacing == "FRONT") "1" else "0")
      activeSessions.add(session)
      return session
    }

    override fun unbindAll() {
      unbindCount += 1
    }

    override fun registerLifecycleObserver(
        lifecycleOwner: LifecycleOwner,
        callbacks: SessionLifecycleCallbacks,
    ): () -> Unit {
      lifecycleCallbacks = callbacks
      return { lifecycleCallbacks = null }
    }

    override fun isLifecycleAtLeastStarted(lifecycleOwner: LifecycleOwner): Boolean = isStarted
  }

  private class FakeBoundSession(
      override val resolvedCameraId: String?,
  ) : BoundCameraSession {
    var observerAttachCount = 0
    var observerDetachCount = 0
    private var listener: ((CameraHardwareStateEvent) -> Unit)? = null

    override fun setSurfaceProvider(provider: Preview.SurfaceProvider?) = Unit

    override fun observeCameraState(onEvent: (CameraHardwareStateEvent) -> Unit): () -> Unit {
      observerAttachCount += 1
      listener = onEvent
      return {
        observerDetachCount += 1
        listener = null
      }
    }

    fun emitState(event: CameraHardwareStateEvent) {
      listener?.invoke(event)
    }

    override suspend fun captureJpegToFile(outputFile: File): SmokeCaptureResult =
        SmokeCaptureResult(
            filePath = outputFile.absolutePath,
            fileSizeBytes = 2048L,
            width = 4080,
            height = 3060,
            captureDurationMs = 45L,
            cameraId = resolvedCameraId ?: "0",
        )
  }
}
