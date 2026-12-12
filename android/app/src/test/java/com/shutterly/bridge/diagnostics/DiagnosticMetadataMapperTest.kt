package com.shutterly.bridge.diagnostics

import com.facebook.react.bridge.WritableArray
import com.facebook.react.bridge.WritableMap
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertSame
import org.junit.Test

class DiagnosticMetadataMapperTest {

  @Test
  fun `toWritableMap populates all fields including echo when present`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = DiagnosticMetadataMapper(mapFactory = { map }, arrayFactory = { array })

    val diagnostics =
        RuntimeDiagnostics(
            platform = "android",
            manufacturer = "samsung",
            model = "SM-S931B",
            brand = "samsung",
            device = "pa1q",
            sdkInt = 35,
            osRelease = "15",
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            appVersion = "1.0",
            buildType = "debug",
            newArchEnabled = true,
            runtimeTimestampMs = 123456789L,
            echo = "hello-s25",
        )

    val result = mapper.toWritableMap(diagnostics)

    assertSame(map, result)
    verify {
      map.putString("platform", "android")
      map.putString("manufacturer", "samsung")
      map.putString("model", "SM-S931B")
      map.putString("brand", "samsung")
      map.putString("device", "pa1q")
      map.putInt("sdkInt", 35)
      map.putString("osRelease", "15")
      array.pushString("arm64-v8a")
      array.pushString("armeabi-v7a")
      map.putArray("supportedAbis", array)
      map.putString("appVersion", "1.0")
      map.putString("buildType", "debug")
      map.putBoolean("newArchEnabled", true)
      map.putDouble("runtimeTimestampMs", 123456789.0)
      map.putString("echo", "hello-s25")
    }
  }

  @Test
  fun `toWritableMap omits echo key when echo is null`() {
    val map = mockk<WritableMap>(relaxed = true)
    val array = mockk<WritableArray>(relaxed = true)
    val mapper = DiagnosticMetadataMapper(mapFactory = { map }, arrayFactory = { array })

    val diagnostics =
        RuntimeDiagnostics(
            platform = "android",
            manufacturer = "samsung",
            model = "SM-S931B",
            brand = "samsung",
            device = "pa1q",
            sdkInt = 35,
            osRelease = "15",
            supportedAbis = emptyList(),
            appVersion = "1.0",
            buildType = "debug",
            newArchEnabled = true,
            runtimeTimestampMs = 99L,
            echo = null,
        )

    mapper.toWritableMap(diagnostics)

    verify(exactly = 0) { map.putString("echo", any()) }
    verify(exactly = 0) { map.putNull("echo") }
    verify(exactly = 0) { array.pushString(any()) }
    verify { map.putArray("supportedAbis", array) }
  }
}
