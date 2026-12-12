package com.shutterly.media

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Persisted user camera preferences stored via Jetpack DataStore. */
data class CameraPreferences(
    val activeCameraId: String? = null,
    val lensFacing: String = DEFAULT_LENS_FACING,
    val aspectRatio: String = DEFAULT_ASPECT_RATIO,
    val timerSeconds: Int = DEFAULT_TIMER_SECONDS,
    val flashMode: String = DEFAULT_FLASH_MODE,
    val gridEnabled: Boolean = false,
    val levelEnabled: Boolean = false,
) {
  companion object {
    const val DEFAULT_LENS_FACING = "BACK"
    const val DEFAULT_ASPECT_RATIO = "4:3"
    const val DEFAULT_TIMER_SECONDS = 0
    const val DEFAULT_FLASH_MODE = "OFF"
  }
}

/** Partial patch applied atomically to [CameraPreferences]. */
data class CameraPreferencesPatch(
    val activeCameraId: String? = null,
    val clearActiveCameraId: Boolean = false,
    val lensFacing: String? = null,
    val aspectRatio: String? = null,
    val timerSeconds: Int? = null,
    val flashMode: String? = null,
    val gridEnabled: Boolean? = null,
    val levelEnabled: Boolean? = null,
)

/** Repository interface for persisting and observing camera UI/engine preferences. */
interface CameraPreferencesRepository {
  val preferencesFlow: Flow<CameraPreferences>

  suspend fun getPreferences(): CameraPreferences

  suspend fun updatePreferences(patch: CameraPreferencesPatch): CameraPreferences

  suspend fun resetPreferences(): CameraPreferences
}

private val Context.cameraPreferencesDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "shutterly_camera_preferences")

/** DataStore-backed implementation of [CameraPreferencesRepository]. */
class DataStoreCameraPreferencesRepository(
    private val dataStore: DataStore<Preferences>,
) : CameraPreferencesRepository {

  constructor(context: Context) : this(context.applicationContext.cameraPreferencesDataStore)

  override val preferencesFlow: Flow<CameraPreferences> =
      dataStore.data
          .catch { exception ->
            if (exception is IOException) {
              emit(emptyPreferences())
            } else {
              throw exception
            }
          }
          .map(::mapPreferences)

  override suspend fun getPreferences(): CameraPreferences = preferencesFlow.first()

  override suspend fun updatePreferences(patch: CameraPreferencesPatch): CameraPreferences {
    val updated =
        dataStore.edit { prefs ->
          if (patch.clearActiveCameraId) {
            prefs.remove(KEY_ACTIVE_CAMERA_ID)
          } else if (patch.activeCameraId != null) {
            val trimmed = patch.activeCameraId.trim()
            if (trimmed.isEmpty()) {
              prefs.remove(KEY_ACTIVE_CAMERA_ID)
            } else {
              prefs[KEY_ACTIVE_CAMERA_ID] = trimmed
            }
          }

          patch.lensFacing?.let { prefs[KEY_LENS_FACING] = normalizeLensFacing(it) }
          patch.aspectRatio?.let { prefs[KEY_ASPECT_RATIO] = normalizeAspectRatio(it) }
          patch.timerSeconds?.let { prefs[KEY_TIMER_SECONDS] = normalizeTimerSeconds(it) }
          patch.flashMode?.let { prefs[KEY_FLASH_MODE] = normalizeFlashMode(it) }
          patch.gridEnabled?.let { prefs[KEY_GRID_ENABLED] = it }
          patch.levelEnabled?.let { prefs[KEY_LEVEL_ENABLED] = it }
        }
    return mapPreferences(updated)
  }

  override suspend fun resetPreferences(): CameraPreferences {
    val cleared = dataStore.edit { prefs -> prefs.clear() }
    return mapPreferences(cleared)
  }

  private fun mapPreferences(prefs: Preferences): CameraPreferences =
      CameraPreferences(
          activeCameraId = prefs[KEY_ACTIVE_CAMERA_ID]?.trim()?.takeIf(String::isNotEmpty),
          lensFacing = normalizeLensFacing(prefs[KEY_LENS_FACING]),
          aspectRatio = normalizeAspectRatio(prefs[KEY_ASPECT_RATIO]),
          timerSeconds = normalizeTimerSeconds(prefs[KEY_TIMER_SECONDS]),
          flashMode = normalizeFlashMode(prefs[KEY_FLASH_MODE]),
          gridEnabled = prefs[KEY_GRID_ENABLED] ?: false,
          levelEnabled = prefs[KEY_LEVEL_ENABLED] ?: false,
      )

  companion object {
    private val KEY_ACTIVE_CAMERA_ID = stringPreferencesKey("active_camera_id")
    private val KEY_LENS_FACING = stringPreferencesKey("lens_facing")
    private val KEY_ASPECT_RATIO = stringPreferencesKey("aspect_ratio")
    private val KEY_TIMER_SECONDS = intPreferencesKey("timer_seconds")
    private val KEY_FLASH_MODE = stringPreferencesKey("flash_mode")
    private val KEY_GRID_ENABLED = booleanPreferencesKey("grid_enabled")
    private val KEY_LEVEL_ENABLED = booleanPreferencesKey("level_enabled")

    @Volatile private var instance: DataStoreCameraPreferencesRepository? = null

    fun getInstance(context: Context): DataStoreCameraPreferencesRepository =
        instance
            ?: synchronized(this) {
              instance
                  ?: DataStoreCameraPreferencesRepository(context.applicationContext).also {
                    instance = it
                  }
            }

    fun normalizeLensFacing(value: String?): String =
        if (value?.trim()?.uppercase() == "FRONT") "FRONT" else "BACK"

    fun normalizeAspectRatio(value: String?): String =
        when (value?.trim()?.lowercase()) {
          "16:9" -> "16:9"
          "1:1" -> "1:1"
          "full" -> "full"
          else -> "4:3"
        }

    fun normalizeTimerSeconds(value: Int?): Int =
        when (value) {
          3,
          10 -> value
          else -> 0
        }

    fun normalizeFlashMode(value: String?): String =
        when (value?.trim()?.uppercase()) {
          "AUTO" -> "AUTO"
          "ON" -> "ON"
          "TORCH" -> "TORCH"
          else -> "OFF"
        }
  }
}
