package com.shutterly.bridge.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeDiagnosticsProviderTest {

  @Test
  fun `collect maps device build info and trims echo`() {
    val buildInfo =
        FakeDeviceBuildInfo(
            manufacturer = " samsung ",
            model = "SM-S931B",
            brand = "samsung",
            device = "pa1q",
            sdkInt = 35,
            osRelease = "15",
            supportedAbis = listOf("arm64-v8a", " ", "armeabi-v7a"),
            appVersion = "1.0",
            buildType = "debug",
            newArchEnabled = true,
        )
    val provider = RuntimeDiagnosticsProvider(buildInfo = buildInfo, clock = { 1_700_000_000_000L })

    val result = provider.collect("  ping-check  ")

    assertEquals("android", result.platform)
    assertEquals("samsung", result.manufacturer)
    assertEquals("SM-S931B", result.model)
    assertEquals("samsung", result.brand)
    assertEquals("pa1q", result.device)
    assertEquals(35, result.sdkInt)
    assertEquals("15", result.osRelease)
    assertEquals(listOf("arm64-v8a", "armeabi-v7a"), result.supportedAbis)
    assertEquals("1.0", result.appVersion)
    assertEquals("debug", result.buildType)
    assertTrue(result.newArchEnabled)
    assertEquals(1_700_000_000_000L, result.runtimeTimestampMs)
    assertEquals("ping-check", result.echo)
  }

  @Test
  fun `collect normalizes blank fields to unknown and blank echo to null`() {
    val buildInfo =
        FakeDeviceBuildInfo(
            manufacturer = "  ",
            model = "",
            brand = "\t",
            device = "",
            sdkInt = 35,
            osRelease = "",
            supportedAbis = emptyList(),
            appVersion = "",
            buildType = " ",
            newArchEnabled = false,
        )
    val provider = RuntimeDiagnosticsProvider(buildInfo = buildInfo, clock = { 42L })

    val result = provider.collect("   ")

    assertEquals(RuntimeDiagnosticsProvider.UNKNOWN_VALUE, result.manufacturer)
    assertEquals(RuntimeDiagnosticsProvider.UNKNOWN_VALUE, result.model)
    assertEquals(RuntimeDiagnosticsProvider.UNKNOWN_VALUE, result.brand)
    assertEquals(RuntimeDiagnosticsProvider.UNKNOWN_VALUE, result.device)
    assertEquals(RuntimeDiagnosticsProvider.UNKNOWN_VALUE, result.osRelease)
    assertEquals(RuntimeDiagnosticsProvider.UNKNOWN_VALUE, result.appVersion)
    assertEquals(RuntimeDiagnosticsProvider.UNKNOWN_VALUE, result.buildType)
    assertTrue(result.supportedAbis.isEmpty())
    assertNull(result.echo)
  }

  private data class FakeDeviceBuildInfo(
      override val manufacturer: String,
      override val model: String,
      override val brand: String,
      override val device: String,
      override val sdkInt: Int,
      override val osRelease: String,
      override val supportedAbis: List<String>,
      override val appVersion: String,
      override val buildType: String,
      override val newArchEnabled: Boolean,
  ) : DeviceBuildInfo
}
