package com.shutterly.media

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ProPresetsStoreTest {

  @get:Rule val tempFolder = TemporaryFolder()

  @Test
  fun `JSON codec round-trips presets with escaped characters and resists corrupted input`() {
    val original =
        listOf(
            ProShootingPreset(
                id = "preset_1",
                name = "Night \"Neon\" \\ Street\n3x",
                createdAtMs = 1000L,
                updatedAtMs = 2000L,
                cameraSettings =
                    ProPresetCameraSettings(
                        cameraId = "0",
                        lensFacing = "BACK",
                        zoomRatio = 3.0f,
                        aspectRatio = "4:3",
                        captureFormat = "JPEG_RAW",
                        proPhotoMode = true,
                        fullResolution = true,
                        isoMode = "MANUAL",
                        manualIso = 800,
                        shutterMode = "MANUAL",
                        manualShutterSpeedNs = 16_666_667L,
                        focusMode = "MANUAL",
                        manualFocusDistanceDiopters = 1.25f,
                        wbMode = "MANUAL",
                        colorTemperatureKelvin = 4200,
                        exposureCompensationIndex = -3,
                    ),
                videoSettings =
                    ProPresetVideoSettings(
                        resolution = "4K",
                        fps = 24,
                        stabilizationMode = "OIS_EIS",
                        codec = "HEVC",
                        bitrateTier = "PRO",
                        hdrMode = "HLG10",
                        audioInputId = "device_42",
                    ),
            ),
        )

    val json = ProPresetsJsonCodec.encode(original)
    val decoded = ProPresetsJsonCodec.decode(json)
    assertEquals(1, decoded.size)
    assertEquals(original[0].id, decoded[0].id)
    assertEquals(original[0].name, decoded[0].name)
    assertEquals(original[0].cameraSettings, decoded[0].cameraSettings)
    assertEquals(original[0].videoSettings, decoded[0].videoSettings)

    // Corrupted JSON falls back cleanly to empty list
    assertTrue(ProPresetsJsonCodec.decode("{broken json").isEmpty())
    assertTrue(ProPresetsJsonCodec.decode(null).isEmpty())
  }

  @Test
  fun `DataStore ProPresetsStore saves, lists, renames, deletes, and survives store reload`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storeScope = TestScope(dispatcher + Job())
        val prefsFile = tempFolder.newFile("pro_presets.preferences_pb")
        prefsFile.delete()
        val dataStore = PreferenceDataStoreFactory.create(scope = storeScope) { prefsFile }

        var now = 10_000L
        val store = ProPresetsStore(dataStore, clockMs = { now })

        assertTrue(store.listPresets().isEmpty())

        val created =
            store.savePreset(
                SaveProPresetRequest(
                    name = "  Golden Hour RAW  ",
                    cameraSettings =
                        ProPresetCameraSettings(
                            cameraId = "0",
                            zoomRatio = 1.0f,
                            captureFormat = "jpeg_raw",
                            proPhotoMode = true,
                            isoMode = "manual",
                            manualIso = 100,
                        ),
                    videoSettings =
                        ProPresetVideoSettings(
                            resolution = "4k",
                            fps = 60,
                            codec = "hevc",
                            bitrateTier = "high",
                            hdrMode = "hlg10",
                        ),
                ),
            )
        assertEquals("Golden Hour RAW", created.name)
        assertEquals("JPEG_RAW", created.cameraSettings.captureFormat)
        assertEquals("HEVC", created.videoSettings.codec)
        assertEquals(60, created.videoSettings.fps)

        now = 20_000L
        val renamed = store.renamePreset(created.id, "Sunset Telephoto")
        assertEquals("Sunset Telephoto", renamed.name)
        assertEquals(20_000L, renamed.updatedAtMs)

        // Reloading via a second ProPresetsStore instance on the same DataStore reads persisted JSON
        val reloadedStore = ProPresetsStore(dataStore)
        val fetched = reloadedStore.getPreset(created.id)
        assertNotNull(fetched)
        assertEquals("Sunset Telephoto", fetched?.name)
        assertEquals("HLG10", fetched?.videoSettings?.hdrMode)

        assertTrue(reloadedStore.deletePreset(created.id))
        assertFalse(reloadedStore.deletePreset(created.id))
        assertNull(reloadedStore.getPreset(created.id))
      }
}
