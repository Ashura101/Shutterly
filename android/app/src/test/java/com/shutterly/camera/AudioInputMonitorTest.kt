package com.shutterly.camera

import android.media.AudioDeviceInfo
import android.media.MediaRecorder
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioInputMonitorTest {

  @Test
  fun `maps Android AudioDeviceInfo types and filters non-microphone sinks`() {
    assertEquals(AudioInputType.BUILTIN, AudioInputRouter.mapDeviceType(AudioDeviceInfo.TYPE_BUILTIN_MIC))
    assertEquals(AudioInputType.WIRED, AudioInputRouter.mapDeviceType(AudioDeviceInfo.TYPE_WIRED_HEADSET))
    assertEquals(AudioInputType.USB, AudioInputRouter.mapDeviceType(AudioDeviceInfo.TYPE_USB_DEVICE))
    assertEquals(AudioInputType.USB, AudioInputRouter.mapDeviceType(AudioDeviceInfo.TYPE_USB_HEADSET))
    assertEquals(AudioInputType.BLUETOOTH, AudioInputRouter.mapDeviceType(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
    assertEquals(
        AudioInputType.BLUETOOTH,
        AudioInputRouter.mapDeviceType(AudioDeviceInfo.TYPE_BLE_HEADSET, sdkInt = Build.VERSION_CODES.S),
    )
    assertNull(AudioInputRouter.mapDeviceType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
  }

  @Test
  fun `plans priority external routing in auto mode and falls back to built-in when disconnected`() {
    val builtin =
        AudioInputDeviceInfo(
            id = "builtin",
            deviceId = 1,
            name = "Built-in Mic",
            type = AudioInputType.BUILTIN,
            isExternal = false,
            isDefault = true,
        )
    val usbMic =
        AudioInputDeviceInfo(
            id = "device_42",
            deviceId = 42,
            name = "Rode VideoMic NTG",
            type = AudioInputType.USB,
            isExternal = true,
            isDefault = false,
        )
    val btMic =
        AudioInputDeviceInfo(
            id = "device_77",
            deviceId = 77,
            name = "Galaxy Buds3 Pro",
            type = AudioInputType.BLUETOOTH,
            isExternal = true,
            isDefault = false,
        )

    // Auto picks USB over Bluetooth and Built-in
    val autoPlan = AudioInputRouter.planRoute(listOf(builtin, btMic, usbMic), "auto")
    assertEquals("device_42", autoPlan.resolvedInput?.id)
    assertEquals(MediaRecorder.AudioSource.MIC, autoPlan.mediaRecorderAudioSource)
    assertFalse(autoPlan.useBluetoothCommunication)
    assertFalse(autoPlan.fallbackToBuiltin)

    // Explicit Bluetooth selection enables SCO/communication routing
    val btPlan = AudioInputRouter.planRoute(listOf(builtin, btMic, usbMic), "device_77")
    assertEquals("device_77", btPlan.resolvedInput?.id)
    assertEquals(MediaRecorder.AudioSource.VOICE_COMMUNICATION, btPlan.mediaRecorderAudioSource)
    assertTrue(btPlan.useBluetoothCommunication)
    assertFalse(btPlan.fallbackToBuiltin)

    // If preferred external mic is unplugged, fall back cleanly to built-in
    val disconnectedPlan = AudioInputRouter.planRoute(listOf(builtin), "device_42")
    assertEquals("builtin", disconnectedPlan.resolvedInput?.id)
    assertEquals(MediaRecorder.AudioSource.CAMCORDER, disconnectedPlan.mediaRecorderAudioSource)
    assertTrue(disconnectedPlan.fallbackToBuiltin)
  }

  @Test
  fun `AudioInputMonitor notifies listeners when devices hot-plug and updates active snapshot`() {
    val fakeSource = FakeAudioDeviceSource()
    val monitor = AudioInputMonitor(fakeSource, clockMs = { 1234L })
    val snapshots = mutableListOf<AudioInputsSnapshot>()
    val unsubscribe = monitor.addListener { snapshots.add(it) }

    assertFalse(monitor.getSnapshot().hasExternalMic)

    // Hot-plug a USB-C mic
    fakeSource.devices =
        listOf(
            fakeSource.builtin,
            AudioInputDeviceInfo(
                id = "device_99",
                deviceId = 99,
                name = "USB-C Lav",
                type = AudioInputType.USB,
                isExternal = true,
                isDefault = false,
            ),
        )
    fakeSource.triggerChanged()

    assertEquals(1, snapshots.size)
    assertTrue(snapshots.last().hasExternalMic)
    assertEquals("device_99", snapshots.last().activeInputId)
    assertEquals(AudioInputType.USB, snapshots.last().activeInputType)

    // Selecting builtin keeps external available but routes activeInputId to builtin
    val manualBuiltin = monitor.setPreferredInputId("builtin")
    assertEquals("builtin", manualBuiltin.activeInputId)
    assertFalse(manualBuiltin.fallbackToBuiltin)

    unsubscribe()
    assertTrue(fakeSource.callbackUnregistered)
  }

  private class FakeAudioDeviceSource : AudioDeviceSource {
    val builtin =
        AudioInputDeviceInfo(
            id = "builtin",
            deviceId = 1,
            name = "Built-in Mic",
            type = AudioInputType.BUILTIN,
            isExternal = false,
            isDefault = true,
        )
    var devices: List<AudioInputDeviceInfo> = listOf(builtin)
    var callbackUnregistered = false
    private var callback: (() -> Unit)? = null

    override fun getInputDevices(): List<AudioInputDeviceInfo> = devices

    override fun registerDeviceCallback(onChanged: () -> Unit): () -> Unit {
      callback = onChanged
      return {
        callback = null
        callbackUnregistered = true
      }
    }

    fun triggerChanged() {
      callback?.invoke()
    }
  }
}
