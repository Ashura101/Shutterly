package com.shutterly.bridge

import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.WritableMap
import com.shutterly.bridge.diagnostics.DiagnosticMetadataMapper
import com.shutterly.bridge.diagnostics.RuntimeDiagnostics
import com.shutterly.bridge.diagnostics.RuntimeDiagnosticsProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NativeDiagnosticsModuleTest {

  @Test
  fun `getRuntimeDiagnostics resolves promise with mapped payload`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)
    val provider = mockk<RuntimeDiagnosticsProvider>()
    val mapper = mockk<DiagnosticMetadataMapper>()
    val promise = mockk<Promise>(relaxed = true)
    val writableMap = mockk<WritableMap>()

    val snapshot =
        RuntimeDiagnostics(
            platform = "android",
            manufacturer = "samsung",
            model = "SM-S931B",
            brand = "samsung",
            device = "pa1q",
            sdkInt = 35,
            osRelease = "15",
            supportedAbis = listOf("arm64-v8a"),
            appVersion = "1.0",
            buildType = "debug",
            newArchEnabled = true,
            runtimeTimestampMs = 1000L,
            echo = "ping",
        )

    every { provider.collect("ping") } returns snapshot
    every { mapper.toWritableMap(snapshot) } returns writableMap

    val module =
        NativeDiagnosticsModule(
            reactContext = reactContext,
            diagnosticsProvider = provider,
            mapper = mapper,
            dispatcher = dispatcher,
        )

    module.getRuntimeDiagnostics("ping", promise)
    advanceUntilIdle()

    verify(exactly = 1) { promise.resolve(writableMap) }
    verify(exactly = 0) { promise.reject(any<String>(), any<String>(), any<Throwable>()) }
    module.invalidate()
  }

  @Test
  fun `getRuntimeDiagnostics rejects promise when provider throws`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val reactContext = mockk<ReactApplicationContext>(relaxed = true)
    val provider = mockk<RuntimeDiagnosticsProvider>()
    val mapper = mockk<DiagnosticMetadataMapper>()
    val promise = mockk<Promise>(relaxed = true)
    val failure = IllegalStateException("boom")

    every { provider.collect(any()) } throws failure

    val module =
        NativeDiagnosticsModule(
            reactContext = reactContext,
            diagnosticsProvider = provider,
            mapper = mapper,
            dispatcher = dispatcher,
        )

    module.getRuntimeDiagnostics(null, promise)
    advanceUntilIdle()

    verify(exactly = 1) {
      promise.reject(NativeDiagnosticsModule.ERROR_CODE, "Failed to collect runtime diagnostics", failure)
    }
    module.invalidate()
  }
}
