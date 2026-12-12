package com.shutterly.bridge.diagnostics

import android.os.Build
import com.shutterly.BuildConfig

/** Immutable snapshot of device and React Native runtime diagnostics. */
data class RuntimeDiagnostics(
    val platform: String,
    val manufacturer: String,
    val model: String,
    val brand: String,
    val device: String,
    val sdkInt: Int,
    val osRelease: String,
    val supportedAbis: List<String>,
    val appVersion: String,
    val buildType: String,
    val newArchEnabled: Boolean,
    val runtimeTimestampMs: Long,
    val echo: String?,
)

/** Abstraction over Android Build and BuildConfig fields for deterministic unit testing. */
interface DeviceBuildInfo {
  val manufacturer: String
  val model: String
  val brand: String
  val device: String
  val sdkInt: Int
  val osRelease: String
  val supportedAbis: List<String>
  val appVersion: String
  val buildType: String
  val newArchEnabled: Boolean
}

object AndroidDeviceBuildInfo : DeviceBuildInfo {
  override val manufacturer: String
    get() = Build.MANUFACTURER ?: ""

  override val model: String
    get() = Build.MODEL ?: ""

  override val brand: String
    get() = Build.BRAND ?: ""

  override val device: String
    get() = Build.DEVICE ?: ""

  override val sdkInt: Int
    get() = Build.VERSION.SDK_INT

  override val osRelease: String
    get() = Build.VERSION.RELEASE ?: ""

  override val supportedAbis: List<String>
    get() = Build.SUPPORTED_ABIS?.toList().orEmpty()

  override val appVersion: String
    get() = BuildConfig.VERSION_NAME

  override val buildType: String
    get() = BuildConfig.BUILD_TYPE

  override val newArchEnabled: Boolean
    get() = BuildConfig.IS_NEW_ARCHITECTURE_ENABLED
}

fun interface Clock {
  fun nowMs(): Long
}

/** Collects and normalizes runtime/device metadata for diagnostic bridge responses. */
class RuntimeDiagnosticsProvider(
    private val buildInfo: DeviceBuildInfo = AndroidDeviceBuildInfo,
    private val clock: Clock = Clock { System.currentTimeMillis() },
) {
  fun collect(echo: String? = null): RuntimeDiagnostics =
      RuntimeDiagnostics(
          platform = "android",
          manufacturer = normalizeField(buildInfo.manufacturer),
          model = normalizeField(buildInfo.model),
          brand = normalizeField(buildInfo.brand),
          device = normalizeField(buildInfo.device),
          sdkInt = buildInfo.sdkInt,
          osRelease = normalizeField(buildInfo.osRelease),
          supportedAbis = buildInfo.supportedAbis.mapNotNull { it.trim().takeIf(String::isNotEmpty) },
          appVersion = normalizeField(buildInfo.appVersion),
          buildType = normalizeField(buildInfo.buildType),
          newArchEnabled = buildInfo.newArchEnabled,
          runtimeTimestampMs = clock.nowMs(),
          echo = echo?.trim()?.takeIf(String::isNotEmpty),
      )

  private fun normalizeField(value: String): String =
      value.trim().ifEmpty { UNKNOWN_VALUE }

  companion object {
    const val UNKNOWN_VALUE = "unknown"
  }
}
