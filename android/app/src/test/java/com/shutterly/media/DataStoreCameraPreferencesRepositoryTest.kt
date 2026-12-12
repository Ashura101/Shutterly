package com.shutterly.media

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreCameraPreferencesRepositoryTest {

  @get:Rule val tempFolder = TemporaryFolder()

  @Test
  fun `persists, partially updates, normalizes, and resets camera preferences`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val storeScope = TestScope(dispatcher + Job())
    val prefsFile = tempFolder.newFile("camera_prefs.preferences_pb")
    prefsFile.delete()
    val dataStore = PreferenceDataStoreFactory.create(scope = storeScope) { prefsFile }
    val repository = DataStoreCameraPreferencesRepository(dataStore)

    val initial = repository.getPreferences()
    assertNull(initial.activeCameraId)
    assertEquals("BACK", initial.lensFacing)
    assertEquals("4:3", initial.aspectRatio)
    assertEquals(0, initial.timerSeconds)
    assertEquals("OFF", initial.flashMode)
    assertFalse(initial.gridEnabled)
    assertFalse(initial.levelEnabled)

    val updated =
        repository.updatePreferences(
            CameraPreferencesPatch(
                activeCameraId = " 2 ",
                lensFacing = "back",
                aspectRatio = "16:9",
                timerSeconds = 3,
                flashMode = "auto",
                gridEnabled = true,
                levelEnabled = true,
            ),
        )
    assertEquals("2", updated.activeCameraId)
    assertEquals("BACK", updated.lensFacing)
    assertEquals("16:9", updated.aspectRatio)
    assertEquals(3, updated.timerSeconds)
    assertEquals("AUTO", updated.flashMode)
    assertTrue(updated.gridEnabled)
    assertTrue(updated.levelEnabled)

    // Partial update keeps untouched fields intact and normalizes invalid inputs
    val partial =
        repository.updatePreferences(
            CameraPreferencesPatch(
                clearActiveCameraId = true,
                lensFacing = "front",
                aspectRatio = "21:9",
                timerSeconds = 7,
                flashMode = "invalid",
            ),
        )
    assertNull(partial.activeCameraId)
    assertEquals("FRONT", partial.lensFacing)
    assertEquals("4:3", partial.aspectRatio)
    assertEquals(0, partial.timerSeconds)
    assertEquals("OFF", partial.flashMode)
    assertTrue(partial.gridEnabled)
    assertTrue(partial.levelEnabled)

    val observed = repository.preferencesFlow.first()
    assertEquals(partial, observed)

    val reset = repository.resetPreferences()
    assertEquals(CameraPreferences(), reset)
  }
}
