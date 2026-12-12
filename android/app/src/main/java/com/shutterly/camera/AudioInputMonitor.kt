package com.shutterly.camera

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

/** Classification of audio capture input devices. */
enum class AudioInputType {
  AUTO,
  BUILTIN,
  WIRED,
  USB,
  BLUETOOTH;

  val isExternal: Boolean
    get() = this == WIRED || this == USB || this == BLUETOOTH

  companion object {
    fun fromString(value: String?): AudioInputType {
      val normalized = value?.trim()?.uppercase()
      return entries.firstOrNull { it.name == normalized }
          ?: throw IllegalArgumentException(
              "Unsupported audio input type '$value'. Expected one of: AUTO, BUILTIN, WIRED, USB, BLUETOOTH.",
          )
    }
  }
}

/** Connected microphone / audio input device metadata exposed across the native bridge. */
data class AudioInputDeviceInfo(
    val id: String,
    val deviceId: Int? = null,
    val name: String,
    val type: AudioInputType,
    val isExternal: Boolean = type.isExternal,
    val isDefault: Boolean = type == AudioInputType.BUILTIN,
    val sampleRates: List<Int> = emptyList(),
    val channelCounts: List<Int> = emptyList(),
)

/** Current connected audio input devices and active routing state. */
data class AudioInputsSnapshot(
    val devices: List<AudioInputDeviceInfo>,
    val selectedInputId: String = DEFAULT_INPUT_ID,
    val activeInputId: String = BUILTIN_FALLBACK_ID,
    val activeInputType: AudioInputType = AudioInputType.BUILTIN,
    val activeInputName: String = DEFAULT_BUILTIN_NAME,
    val hasExternalMic: Boolean = false,
    val fallbackToBuiltin: Boolean = false,
    val timestampMs: Long = 0L,
) {
  companion object {
    const val DEFAULT_INPUT_ID = "auto"
    const val BUILTIN_FALLBACK_ID = "builtin"
    const val DEFAULT_BUILTIN_NAME = "Built-in Mic"
  }
}

/** Resolved recording audio route passed to [CameraSessionBackend.startVideoRecording]. */
data class AudioRoutePlan(
    val resolvedInput: AudioInputDeviceInfo?,
    val mediaRecorderAudioSource: Int = MediaRecorder.AudioSource.CAMCORDER,
    val preferredDeviceId: Int? = null,
    val useBluetoothCommunication: Boolean = false,
    val fallbackToBuiltin: Boolean = false,
)

/** Abstraction over Android [AudioManager] input probing and routing for JVM unit testability. */
internal interface AudioDeviceSource {
  fun getInputDevices(): List<AudioInputDeviceInfo>

  fun registerDeviceCallback(onChanged: () -> Unit): () -> Unit

  fun prepareAudioRoute(plan: AudioRoutePlan) {}

  fun releaseAudioRoute() {}
}

/** Pure Kotlin audio input mapper and routing/fallback planner. */
internal object AudioInputRouter {

  fun mapDeviceType(androidDeviceType: Int, sdkInt: Int = Build.VERSION.SDK_INT): AudioInputType? =
      when {
        androidDeviceType == AudioDeviceInfo.TYPE_BUILTIN_MIC -> AudioInputType.BUILTIN
        androidDeviceType == AudioDeviceInfo.TYPE_WIRED_HEADSET -> AudioInputType.WIRED
        androidDeviceType == AudioDeviceInfo.TYPE_USB_DEVICE ||
            androidDeviceType == AudioDeviceInfo.TYPE_USB_HEADSET ||
            androidDeviceType == AudioDeviceInfo.TYPE_USB_ACCESSORY -> AudioInputType.USB
        androidDeviceType == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioInputType.BLUETOOTH
        sdkInt >= Build.VERSION_CODES.S &&
            androidDeviceType == AudioDeviceInfo.TYPE_BLE_HEADSET -> AudioInputType.BLUETOOTH
        else -> null
      }

  fun defaultNameForType(type: AudioInputType, productName: String?): String {
    val trimmed = productName?.trim()?.takeIf(String::isNotEmpty)
    if (trimmed != null) return trimmed
    return when (type) {
      AudioInputType.AUTO -> "Auto"
      AudioInputType.BUILTIN -> AudioInputsSnapshot.DEFAULT_BUILTIN_NAME
      AudioInputType.WIRED -> "Wired Headset Mic"
      AudioInputType.USB -> "USB-C Microphone"
      AudioInputType.BLUETOOTH -> "Bluetooth Mic"
    }
  }

  fun resolveSnapshot(
      connectedDevices: List<AudioInputDeviceInfo>,
      selectedInputId: String,
      timestampMs: Long = 0L,
  ): AudioInputsSnapshot {
    val normalizedSelected =
        selectedInputId.trim().takeIf(String::isNotEmpty) ?: AudioInputsSnapshot.DEFAULT_INPUT_ID
    val plan = planRoute(connectedDevices, normalizedSelected)
    val active = plan.resolvedInput
    val hasExternal = connectedDevices.any { it.isExternal }
    return AudioInputsSnapshot(
        devices = connectedDevices,
        selectedInputId = normalizedSelected,
        activeInputId = active?.id ?: AudioInputsSnapshot.BUILTIN_FALLBACK_ID,
        activeInputType = active?.type ?: AudioInputType.BUILTIN,
        activeInputName = active?.name ?: AudioInputsSnapshot.DEFAULT_BUILTIN_NAME,
        hasExternalMic = hasExternal,
        fallbackToBuiltin = plan.fallbackToBuiltin,
        timestampMs = timestampMs,
    )
  }

  fun planRoute(
      connectedDevices: List<AudioInputDeviceInfo>,
      selectedInputId: String,
  ): AudioRoutePlan {
    val builtin =
        connectedDevices.firstOrNull { it.type == AudioInputType.BUILTIN }
            ?: AudioInputDeviceInfo(
                id = AudioInputsSnapshot.BUILTIN_FALLBACK_ID,
                deviceId = null,
                name = AudioInputsSnapshot.DEFAULT_BUILTIN_NAME,
                type = AudioInputType.BUILTIN,
                isExternal = false,
                isDefault = true,
            )

    val normalizedId = selectedInputId.trim().ifEmpty { AudioInputsSnapshot.DEFAULT_INPUT_ID }
    if (normalizedId.equals(AudioInputsSnapshot.DEFAULT_INPUT_ID, ignoreCase = true)) {
      val preferredExternal = selectPriorityExternal(connectedDevices)
      val chosen = preferredExternal ?: builtin
      return buildPlanForDevice(chosen, fallbackToBuiltin = false)
    }

    if (normalizedId.equals(AudioInputsSnapshot.BUILTIN_FALLBACK_ID, ignoreCase = true)) {
      return buildPlanForDevice(builtin, fallbackToBuiltin = false)
    }

    val exactMatch = connectedDevices.firstOrNull { it.id == normalizedId }
    if (exactMatch != null) {
      return buildPlanForDevice(exactMatch, fallbackToBuiltin = false)
    }

    // Selected external mic is disconnected -> fall back automatically to built-in mic
    return buildPlanForDevice(builtin, fallbackToBuiltin = true)
  }

  private fun selectPriorityExternal(devices: List<AudioInputDeviceInfo>): AudioInputDeviceInfo? =
      devices.firstOrNull { it.type == AudioInputType.USB }
          ?: devices.firstOrNull { it.type == AudioInputType.WIRED }
          ?: devices.firstOrNull { it.type == AudioInputType.BLUETOOTH }

  private fun buildPlanForDevice(
      device: AudioInputDeviceInfo,
      fallbackToBuiltin: Boolean,
  ): AudioRoutePlan =
      when (device.type) {
        AudioInputType.USB, AudioInputType.WIRED ->
            AudioRoutePlan(
                resolvedInput = device,
                mediaRecorderAudioSource = MediaRecorder.AudioSource.MIC,
                preferredDeviceId = device.deviceId,
                useBluetoothCommunication = false,
                fallbackToBuiltin = fallbackToBuiltin,
            )
        AudioInputType.BLUETOOTH ->
            AudioRoutePlan(
                resolvedInput = device,
                mediaRecorderAudioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                preferredDeviceId = device.deviceId,
                useBluetoothCommunication = true,
                fallbackToBuiltin = fallbackToBuiltin,
            )
        AudioInputType.BUILTIN, AudioInputType.AUTO ->
            AudioRoutePlan(
                resolvedInput = device,
                mediaRecorderAudioSource = MediaRecorder.AudioSource.CAMCORDER,
                preferredDeviceId = device.deviceId,
                useBluetoothCommunication = false,
                fallbackToBuiltin = fallbackToBuiltin,
            )
      }
}

/** Platform [AudioDeviceSource] backed by Android [AudioManager]. */
internal class AndroidAudioDeviceSource(
    private val context: Context,
) : AudioDeviceSource {

  private val audioManager: AudioManager?
    get() = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

  override fun getInputDevices(): List<AudioInputDeviceInfo> {
    val manager = audioManager ?: return emptyList()
    val rawDevices = manager.getDevices(AudioManager.GET_DEVICES_INPUTS)
    val mapped = mutableListOf<AudioInputDeviceInfo>()
    for (info in rawDevices) {
      val type = AudioInputRouter.mapDeviceType(info.type) ?: continue
      val label = AudioInputRouter.defaultNameForType(type, info.productName?.toString())
      mapped.add(
          AudioInputDeviceInfo(
              id = if (type == AudioInputType.BUILTIN) AudioInputsSnapshot.BUILTIN_FALLBACK_ID else "device_${info.id}",
              deviceId = info.id,
              name = label,
              type = type,
              isExternal = type.isExternal,
              isDefault = type == AudioInputType.BUILTIN,
              sampleRates = info.sampleRates.toList(),
              channelCounts = info.channelCounts.toList(),
          ),
      )
    }
    return mapped.distinctBy { it.id }
  }

  override fun registerDeviceCallback(onChanged: () -> Unit): () -> Unit {
    val manager = audioManager ?: return {}
    val callback =
        object : AudioDeviceCallback() {
          override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            onChanged()
          }

          override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            onChanged()
          }
        }
    val handler = Handler(Looper.getMainLooper())
    manager.registerAudioDeviceCallback(callback, handler)
    return { runCatching { manager.unregisterAudioDeviceCallback(callback) } }
  }

  @Suppress("DEPRECATION")
  override fun prepareAudioRoute(plan: AudioRoutePlan) {
    val manager = audioManager ?: return
    if (!plan.useBluetoothCommunication) {
      releaseAudioRoute()
      return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val target =
          plan.preferredDeviceId?.let { targetId ->
            manager.availableCommunicationDevices.firstOrNull { it.id == targetId }
          }
              ?: manager.availableCommunicationDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
              }
      if (target != null) {
        runCatching { manager.setCommunicationDevice(target) }
      }
    } else {
      runCatching {
        manager.startBluetoothSco()
        manager.isBluetoothScoOn = true
      }
    }
  }

  @Suppress("DEPRECATION")
  override fun releaseAudioRoute() {
    val manager = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      runCatching { manager.clearCommunicationDevice() }
    } else {
      runCatching {
        if (manager.isBluetoothScoOn) {
          manager.isBluetoothScoOn = false
          manager.stopBluetoothSco()
        }
      }
    }
  }
}

/** Coordinates connected input enumeration, change callbacks, and active audio routing. */
internal class AudioInputMonitor(
    private val deviceSource: AudioDeviceSource,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
  private val listeners = CopyOnWriteArraySet<(AudioInputsSnapshot) -> Unit>()
  @Volatile private var selectedInputId: String = AudioInputsSnapshot.DEFAULT_INPUT_ID
  private var callbackUnsubscribe: (() -> Unit)? = null

  fun start() {
    if (callbackUnsubscribe != null) return
    callbackUnsubscribe =
        deviceSource.registerDeviceCallback {
          val snapshot = getSnapshot()
          listeners.forEach { it(snapshot) }
        }
  }

  fun stop() {
    callbackUnsubscribe?.invoke()
    callbackUnsubscribe = null
    deviceSource.releaseAudioRoute()
  }

  fun addListener(listener: (AudioInputsSnapshot) -> Unit): () -> Unit {
    listeners.add(listener)
    start()
    return {
      listeners.remove(listener)
      if (listeners.isEmpty()) {
        stop()
      }
    }
  }

  fun getSelectedInputId(): String = selectedInputId

  fun setPreferredInputId(inputId: String): AudioInputsSnapshot {
    selectedInputId =
        inputId.trim().takeIf(String::isNotEmpty) ?: AudioInputsSnapshot.DEFAULT_INPUT_ID
    val snapshot = getSnapshot()
    listeners.forEach { it(snapshot) }
    return snapshot
  }

  fun getSnapshot(): AudioInputsSnapshot =
      AudioInputRouter.resolveSnapshot(
          connectedDevices = deviceSource.getInputDevices(),
          selectedInputId = selectedInputId,
          timestampMs = clockMs(),
      )

  fun planRouteForRecording(overrideInputId: String? = null): AudioRoutePlan {
    val effectiveId = overrideInputId?.trim()?.takeIf(String::isNotEmpty) ?: selectedInputId
    return AudioInputRouter.planRoute(deviceSource.getInputDevices(), effectiveId)
  }

  fun prepareRoute(plan: AudioRoutePlan) {
    deviceSource.prepareAudioRoute(plan)
  }

  fun releaseRoute() {
    deviceSource.releaseAudioRoute()
  }
}
