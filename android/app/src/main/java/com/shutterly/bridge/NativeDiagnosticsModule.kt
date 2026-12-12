package com.shutterly.bridge

import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.module.annotations.ReactModule
import com.shutterly.bridge.diagnostics.DiagnosticMetadataMapper
import com.shutterly.bridge.diagnostics.RuntimeDiagnosticsProvider
import com.shutterly.bridge.generated.NativeDiagnosticsSpec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Thin TurboModule adapter exposing device and New Architecture runtime metadata to TypeScript.
 */
@ReactModule(name = NativeDiagnosticsSpec.NAME)
class NativeDiagnosticsModule(
    reactContext: ReactApplicationContext,
    private val diagnosticsProvider: RuntimeDiagnosticsProvider = RuntimeDiagnosticsProvider(),
    private val mapper: DiagnosticMetadataMapper = DiagnosticMetadataMapper(),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : NativeDiagnosticsSpec(reactContext) {

  private val scope = CoroutineScope(SupervisorJob() + dispatcher)

  override fun getRuntimeDiagnostics(echo: String?, promise: Promise) {
    scope.launch {
      try {
        val snapshot = diagnosticsProvider.collect(echo)
        promise.resolve(mapper.toWritableMap(snapshot))
      } catch (t: Throwable) {
        promise.reject(ERROR_CODE, "Failed to collect runtime diagnostics", t)
      }
    }
  }

  override fun invalidate() {
    scope.cancel()
    super.invalidate()
  }

  companion object {
    const val ERROR_CODE = "E_DIAGNOSTICS_FAILED"
  }
}
