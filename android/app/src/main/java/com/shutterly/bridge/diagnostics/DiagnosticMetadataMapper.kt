package com.shutterly.bridge.diagnostics

import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.WritableArray
import com.facebook.react.bridge.WritableMap

/** Maps [RuntimeDiagnostics] into a React Native [WritableMap] bridge payload. */
class DiagnosticMetadataMapper(
    private val mapFactory: () -> WritableMap = { Arguments.createMap() },
    private val arrayFactory: () -> WritableArray = { Arguments.createArray() },
) {
  fun toWritableMap(diagnostics: RuntimeDiagnostics): WritableMap {
    val map = mapFactory()
    map.putString("platform", diagnostics.platform)
    map.putString("manufacturer", diagnostics.manufacturer)
    map.putString("model", diagnostics.model)
    map.putString("brand", diagnostics.brand)
    map.putString("device", diagnostics.device)
    map.putInt("sdkInt", diagnostics.sdkInt)
    map.putString("osRelease", diagnostics.osRelease)

    val abis = arrayFactory()
    diagnostics.supportedAbis.forEach { abi -> abis.pushString(abi) }
    map.putArray("supportedAbis", abis)

    map.putString("appVersion", diagnostics.appVersion)
    map.putString("buildType", diagnostics.buildType)
    map.putBoolean("newArchEnabled", diagnostics.newArchEnabled)
    map.putDouble("runtimeTimestampMs", diagnostics.runtimeTimestampMs.toDouble())

    if (diagnostics.echo != null) {
      map.putString("echo", diagnostics.echo)
    }

    return map
  }
}
