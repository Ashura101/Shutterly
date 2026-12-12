package com.shutterly.media

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Camera/still/manual settings captured inside a [ProShootingPreset]. */
data class ProPresetCameraSettings(
    val cameraId: String? = null,
    val lensFacing: String = "BACK",
    val zoomRatio: Float? = null,
    val aspectRatio: String = "4:3",
    val captureFormat: String = "JPEG",
    val proPhotoMode: Boolean = false,
    val fullResolution: Boolean = false,
    val isoMode: String = "AUTO",
    val manualIso: Int? = null,
    val shutterMode: String = "AUTO",
    val manualShutterSpeedNs: Long? = null,
    val focusMode: String = "AUTO",
    val manualFocusDistanceDiopters: Float? = null,
    val wbMode: String = "AUTO",
    val colorTemperatureKelvin: Int? = null,
    val exposureCompensationIndex: Int = 0,
)

/** Video pipeline profile captured inside a [ProShootingPreset]. */
data class ProPresetVideoSettings(
    val resolution: String = "4K",
    val fps: Int = 30,
    val stabilizationMode: String = "EIS",
    val codec: String = "H264",
    val bitrateTier: String = "STANDARD",
    val hdrMode: String = "SDR",
    val audioInputId: String = "auto",
)

/** Persisted custom shooting preset combining Pro still, lens, and video settings. */
data class ProShootingPreset(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val cameraSettings: ProPresetCameraSettings = ProPresetCameraSettings(),
    val videoSettings: ProPresetVideoSettings = ProPresetVideoSettings(),
)

/** Request to create or update a [ProShootingPreset]. */
data class SaveProPresetRequest(
    val id: String? = null,
    val name: String,
    val cameraSettings: ProPresetCameraSettings = ProPresetCameraSettings(),
    val videoSettings: ProPresetVideoSettings = ProPresetVideoSettings(),
)

/** Repository contract for custom Pro shooting presets. */
interface ProPresetsRepository {
  val presetsFlow: Flow<List<ProShootingPreset>>

  suspend fun listPresets(): List<ProShootingPreset>

  suspend fun getPreset(presetId: String): ProShootingPreset?

  suspend fun savePreset(request: SaveProPresetRequest): ProShootingPreset

  suspend fun renamePreset(presetId: String, newName: String): ProShootingPreset

  suspend fun deletePreset(presetId: String): Boolean

  suspend fun clearPresets()
}

private val Context.proPresetsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "shutterly_pro_presets")

/**
 * DataStore JSON-persisted store for custom shooting presets (`save`, `list`, `get`, `rename`,
 * `delete`). Uses pure Kotlin RFC-8259 JSON serialization so JVM tests run without Android stubs.
 */
class ProPresetsStore(
    private val dataStore: DataStore<Preferences>,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) : ProPresetsRepository {

  constructor(context: Context) : this(context.applicationContext.proPresetsDataStore)

  private val idSeq = AtomicLong(0L)

  override val presetsFlow: Flow<List<ProShootingPreset>> =
      dataStore.data
          .catch { exception ->
            if (exception is IOException) {
              emit(emptyPreferences())
            } else {
              throw exception
            }
          }
          .map { prefs ->
            val rawJson = prefs[KEY_PRESETS_JSON]
            ProPresetsJsonCodec.decode(rawJson)
          }

  override suspend fun listPresets(): List<ProShootingPreset> = presetsFlow.first()

  override suspend fun getPreset(presetId: String): ProShootingPreset? {
    val normalizedId = presetId.trim()
    if (normalizedId.isEmpty()) return null
    return listPresets().firstOrNull { it.id == normalizedId }
  }

  override suspend fun savePreset(request: SaveProPresetRequest): ProShootingPreset {
    val sanitizedName = sanitizePresetName(request.name)
    val nowMs = clockMs()
    val requestedId = request.id?.trim()?.takeIf(String::isNotEmpty)
    var savedPreset: ProShootingPreset? = null

    dataStore.edit { prefs ->
      val current = ProPresetsJsonCodec.decode(prefs[KEY_PRESETS_JSON]).toMutableList()
      val existingIndex =
          if (requestedId != null) current.indexOfFirst { it.id == requestedId } else -1
      val nextPreset =
          if (existingIndex >= 0) {
            val existing = current[existingIndex]
            existing.copy(
                name = sanitizedName,
                updatedAtMs = nowMs,
                cameraSettings = normalizeCameraSettings(request.cameraSettings),
                videoSettings = normalizeVideoSettings(request.videoSettings),
            ).also { current[existingIndex] = it }
          } else {
            val generatedId = requestedId ?: "preset_${nowMs}_${idSeq.incrementAndGet()}"
            ProShootingPreset(
                id = generatedId,
                name = sanitizedName,
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
                cameraSettings = normalizeCameraSettings(request.cameraSettings),
                videoSettings = normalizeVideoSettings(request.videoSettings),
            ).also { current.add(0, it) }
          }
      savedPreset = nextPreset
      prefs[KEY_PRESETS_JSON] = ProPresetsJsonCodec.encode(current)
    }

    return savedPreset!!
  }

  override suspend fun renamePreset(presetId: String, newName: String): ProShootingPreset {
    val normalizedId = presetId.trim()
    require(normalizedId.isNotEmpty()) { "Preset ID must not be empty." }
    val sanitizedName = sanitizePresetName(newName)
    val nowMs = clockMs()
    var renamedPreset: ProShootingPreset? = null

    dataStore.edit { prefs ->
      val current = ProPresetsJsonCodec.decode(prefs[KEY_PRESETS_JSON]).toMutableList()
      val idx = current.indexOfFirst { it.id == normalizedId }
      if (idx < 0) {
        throw NoSuchElementException("Preset '$normalizedId' was not found.")
      }
      val updated = current[idx].copy(name = sanitizedName, updatedAtMs = nowMs)
      current[idx] = updated
      renamedPreset = updated
      prefs[KEY_PRESETS_JSON] = ProPresetsJsonCodec.encode(current)
    }

    return renamedPreset!!
  }

  override suspend fun deletePreset(presetId: String): Boolean {
    val normalizedId = presetId.trim()
    if (normalizedId.isEmpty()) return false
    var removed = false

    dataStore.edit { prefs ->
      val current = ProPresetsJsonCodec.decode(prefs[KEY_PRESETS_JSON]).toMutableList()
      removed = current.removeAll { it.id == normalizedId }
      if (removed) {
        prefs[KEY_PRESETS_JSON] = ProPresetsJsonCodec.encode(current)
      }
    }

    return removed
  }

  override suspend fun clearPresets() {
    dataStore.edit { prefs -> prefs.remove(KEY_PRESETS_JSON) }
  }

  private fun sanitizePresetName(rawName: String): String {
    val trimmed = rawName.trim()
    require(trimmed.isNotEmpty()) { "Preset name must not be blank." }
    return trimmed.take(MAX_PRESET_NAME_LENGTH)
  }

  private fun normalizeCameraSettings(settings: ProPresetCameraSettings): ProPresetCameraSettings =
      settings.copy(
          cameraId = settings.cameraId?.trim()?.takeIf(String::isNotEmpty),
          lensFacing = if (settings.lensFacing.trim().equals("FRONT", true)) "FRONT" else "BACK",
          aspectRatio = DataStoreCameraPreferencesRepository.normalizeAspectRatio(settings.aspectRatio),
          captureFormat = settings.captureFormat.trim().uppercase().ifEmpty { "JPEG" },
          isoMode = settings.isoMode.trim().uppercase().ifEmpty { "AUTO" },
          shutterMode = settings.shutterMode.trim().uppercase().ifEmpty { "AUTO" },
          focusMode = settings.focusMode.trim().uppercase().ifEmpty { "AUTO" },
          wbMode = settings.wbMode.trim().uppercase().ifEmpty { "AUTO" },
      )

  private fun normalizeVideoSettings(settings: ProPresetVideoSettings): ProPresetVideoSettings =
      settings.copy(
          resolution = settings.resolution.trim().uppercase().ifEmpty { "4K" },
          fps = if (settings.fps in listOf(24, 30, 60)) settings.fps else 30,
          stabilizationMode = settings.stabilizationMode.trim().uppercase().ifEmpty { "EIS" },
          codec = settings.codec.trim().uppercase().ifEmpty { "H264" },
          bitrateTier = settings.bitrateTier.trim().uppercase().ifEmpty { "STANDARD" },
          hdrMode = settings.hdrMode.trim().uppercase().ifEmpty { "SDR" },
          audioInputId = settings.audioInputId.trim().ifEmpty { "auto" },
      )

  companion object {
    const val MAX_PRESET_NAME_LENGTH = 48
    private val KEY_PRESETS_JSON = stringPreferencesKey("pro_presets_json_v1")

    @Volatile private var instance: ProPresetsStore? = null

    fun getInstance(context: Context): ProPresetsStore =
        instance
            ?: synchronized(this) {
              instance
                  ?: ProPresetsStore(context.applicationContext).also { instance = it }
            }
  }
}

/** Pure Kotlin RFC-8259 JSON codec for [ProShootingPreset] persistence. */
internal object ProPresetsJsonCodec {
  private const val SCHEMA_VERSION = 1

  fun encode(presets: List<ProShootingPreset>): String {
    val sb = StringBuilder(presets.size * 256 + 32)
    sb.append("{\"version\":").append(SCHEMA_VERSION).append(",\"presets\":[")
    presets.forEachIndexed { index, preset ->
      if (index > 0) sb.append(',')
      appendPreset(sb, preset)
    }
    sb.append("]}")
    return sb.toString()
  }

  fun decode(rawJson: String?): List<ProShootingPreset> {
    if (rawJson.isNullOrBlank()) return emptyList()
    return runCatching {
      val root = JsonReader(rawJson).readValue() as? Map<*, *> ?: return emptyList()
      val items = root["presets"] as? List<*> ?: return emptyList()
      items.mapNotNull { entry -> (entry as? Map<*, *>)?.let(::parsePreset) }
    }.getOrDefault(emptyList())
  }

  private fun parsePreset(map: Map<*, *>): ProShootingPreset? {
    val id = (map["id"] as? String)?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val name = (map["name"] as? String)?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val createdAtMs = (map["createdAtMs"] as? Number)?.toLong() ?: 0L
    val updatedAtMs = (map["updatedAtMs"] as? Number)?.toLong() ?: createdAtMs
    val camMap = map["cameraSettings"] as? Map<*, *> ?: emptyMap<String, Any?>()
    val vidMap = map["videoSettings"] as? Map<*, *> ?: emptyMap<String, Any?>()

    val cameraSettings =
        ProPresetCameraSettings(
            cameraId = camMap["cameraId"] as? String,
            lensFacing = (camMap["lensFacing"] as? String) ?: "BACK",
            zoomRatio = (camMap["zoomRatio"] as? Number)?.toFloat(),
            aspectRatio = (camMap["aspectRatio"] as? String) ?: "4:3",
            captureFormat = (camMap["captureFormat"] as? String) ?: "JPEG",
            proPhotoMode = camMap["proPhotoMode"] as? Boolean ?: false,
            fullResolution = camMap["fullResolution"] as? Boolean ?: false,
            isoMode = (camMap["isoMode"] as? String) ?: "AUTO",
            manualIso = (camMap["manualIso"] as? Number)?.toInt(),
            shutterMode = (camMap["shutterMode"] as? String) ?: "AUTO",
            manualShutterSpeedNs = (camMap["manualShutterSpeedNs"] as? Number)?.toLong(),
            focusMode = (camMap["focusMode"] as? String) ?: "AUTO",
            manualFocusDistanceDiopters =
                (camMap["manualFocusDistanceDiopters"] as? Number)?.toFloat(),
            wbMode = (camMap["wbMode"] as? String) ?: "AUTO",
            colorTemperatureKelvin = (camMap["colorTemperatureKelvin"] as? Number)?.toInt(),
            exposureCompensationIndex =
                (camMap["exposureCompensationIndex"] as? Number)?.toInt() ?: 0,
        )

    val videoSettings =
        ProPresetVideoSettings(
            resolution = (vidMap["resolution"] as? String) ?: "4K",
            fps = (vidMap["fps"] as? Number)?.toInt() ?: 30,
            stabilizationMode = (vidMap["stabilizationMode"] as? String) ?: "EIS",
            codec = (vidMap["codec"] as? String) ?: "H264",
            bitrateTier = (vidMap["bitrateTier"] as? String) ?: "STANDARD",
            hdrMode = (vidMap["hdrMode"] as? String) ?: "SDR",
            audioInputId = (vidMap["audioInputId"] as? String) ?: "auto",
        )

    return ProShootingPreset(
        id = id,
        name = name,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        cameraSettings = cameraSettings,
        videoSettings = videoSettings,
    )
  }

  private fun appendPreset(sb: StringBuilder, preset: ProShootingPreset) {
    sb.append('{')
    appendField(sb, "id", preset.id, first = true)
    appendField(sb, "name", preset.name)
    appendLongField(sb, "createdAtMs", preset.createdAtMs)
    appendLongField(sb, "updatedAtMs", preset.updatedAtMs)
    sb.append(",\"cameraSettings\":")
    appendCameraSettings(sb, preset.cameraSettings)
    sb.append(",\"videoSettings\":")
    appendVideoSettings(sb, preset.videoSettings)
    sb.append('}')
  }

  private fun appendCameraSettings(sb: StringBuilder, cam: ProPresetCameraSettings) {
    sb.append('{')
    appendNullableStringField(sb, "cameraId", cam.cameraId, first = true)
    appendField(sb, "lensFacing", cam.lensFacing)
    appendNullableFloatField(sb, "zoomRatio", cam.zoomRatio)
    appendField(sb, "aspectRatio", cam.aspectRatio)
    appendField(sb, "captureFormat", cam.captureFormat)
    appendBooleanField(sb, "proPhotoMode", cam.proPhotoMode)
    appendBooleanField(sb, "fullResolution", cam.fullResolution)
    appendField(sb, "isoMode", cam.isoMode)
    appendNullableIntField(sb, "manualIso", cam.manualIso)
    appendField(sb, "shutterMode", cam.shutterMode)
    appendNullableLongField(sb, "manualShutterSpeedNs", cam.manualShutterSpeedNs)
    appendField(sb, "focusMode", cam.focusMode)
    appendNullableFloatField(sb, "manualFocusDistanceDiopters", cam.manualFocusDistanceDiopters)
    appendField(sb, "wbMode", cam.wbMode)
    appendNullableIntField(sb, "colorTemperatureKelvin", cam.colorTemperatureKelvin)
    appendIntField(sb, "exposureCompensationIndex", cam.exposureCompensationIndex)
    sb.append('}')
  }

  private fun appendVideoSettings(sb: StringBuilder, vid: ProPresetVideoSettings) {
    sb.append('{')
    appendField(sb, "resolution", vid.resolution, first = true)
    appendIntField(sb, "fps", vid.fps)
    appendField(sb, "stabilizationMode", vid.stabilizationMode)
    appendField(sb, "codec", vid.codec)
    appendField(sb, "bitrateTier", vid.bitrateTier)
    appendField(sb, "hdrMode", vid.hdrMode)
    appendField(sb, "audioInputId", vid.audioInputId)
    sb.append('}')
  }

  private fun appendField(sb: StringBuilder, key: String, value: String, first: Boolean = false) {
    if (!first) sb.append(',')
    appendJsonString(sb, key)
    sb.append(':')
    appendJsonString(sb, value)
  }

  private fun appendNullableStringField(
      sb: StringBuilder,
      key: String,
      value: String?,
      first: Boolean = false,
  ) {
    if (!first) sb.append(',')
    appendJsonString(sb, key)
    sb.append(':')
    if (value == null) sb.append("null") else appendJsonString(sb, value)
  }

  private fun appendBooleanField(sb: StringBuilder, key: String, value: Boolean) {
    sb.append(',')
    appendJsonString(sb, key)
    sb.append(':').append(value)
  }

  private fun appendIntField(sb: StringBuilder, key: String, value: Int) {
    sb.append(',')
    appendJsonString(sb, key)
    sb.append(':').append(value)
  }

  private fun appendLongField(sb: StringBuilder, key: String, value: Long) {
    sb.append(',')
    appendJsonString(sb, key)
    sb.append(':').append(value)
  }

  private fun appendNullableIntField(sb: StringBuilder, key: String, value: Int?) {
    sb.append(',')
    appendJsonString(sb, key)
    sb.append(':').append(value?.toString() ?: "null")
  }

  private fun appendNullableLongField(sb: StringBuilder, key: String, value: Long?) {
    sb.append(',')
    appendJsonString(sb, key)
    sb.append(':').append(value?.toString() ?: "null")
  }

  private fun appendNullableFloatField(sb: StringBuilder, key: String, value: Float?) {
    sb.append(',')
    appendJsonString(sb, key)
    sb.append(':')
    if (value == null || !value.isFinite()) sb.append("null") else sb.append(value)
  }

  private fun appendJsonString(sb: StringBuilder, text: String) {
    sb.append('"')
    for (ch in text) {
      when (ch) {
        '"' -> sb.append("\\\"")
        '\\' -> sb.append("\\\\")
        '\b' -> sb.append("\\b")
        '\u000C' -> sb.append("\\f")
        '\n' -> sb.append("\\n")
        '\r' -> sb.append("\\r")
        '\t' -> sb.append("\\t")
        else ->
            if (ch.code < 0x20) {
              sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
            } else {
              sb.append(ch)
            }
      }
    }
    sb.append('"')
  }

  private class JsonReader(private val input: String) {
    private var pos = 0

    fun readValue(): Any? {
      skipWhitespace()
      if (pos >= input.length) throw IllegalArgumentException("Unexpected end of JSON")
      return when (val ch = input[pos]) {
        '{' -> readObject()
        '[' -> readArray()
        '"' -> readString()
        't' -> expectLiteral("true", true)
        'f' -> expectLiteral("false", false)
        'n' -> expectLiteral("null", null)
        '-', in '0'..'9' -> readNumber()
        else -> throw IllegalArgumentException("Unexpected JSON char '$ch' at $pos")
      }
    }

    private fun readObject(): Map<String, Any?> {
      pos += 1 // '{'
      val map = LinkedHashMap<String, Any?>()
      skipWhitespace()
      if (peek() == '}') {
        pos += 1
        return map
      }
      while (true) {
        skipWhitespace()
        val key = readString()
        skipWhitespace()
        expectChar(':')
        val value = readValue()
        map[key] = value
        skipWhitespace()
        when (peek()) {
          ',' -> pos += 1
          '}' -> {
            pos += 1
            return map
          }
          else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
        }
      }
    }

    private fun readArray(): List<Any?> {
      pos += 1 // '['
      val list = ArrayList<Any?>()
      skipWhitespace()
      if (peek() == ']') {
        pos += 1
        return list
      }
      while (true) {
        list.add(readValue())
        skipWhitespace()
        when (peek()) {
          ',' -> pos += 1
          ']' -> {
            pos += 1
            return list
          }
          else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
        }
      }
    }

    private fun readString(): String {
      expectChar('"')
      val sb = StringBuilder()
      while (pos < input.length) {
        val ch = input[pos++]
        when (ch) {
          '"' -> return sb.toString()
          '\\' -> {
            if (pos >= input.length) throw IllegalArgumentException("Unterminated escape")
            val esc = input[pos++]
            when (esc) {
              '"', '\\', '/' -> sb.append(esc)
              'b' -> sb.append('\b')
              'f' -> sb.append('\u000C')
              'n' -> sb.append('\n')
              'r' -> sb.append('\r')
              't' -> sb.append('\t')
              'u' -> {
                if (pos + 4 > input.length) throw IllegalArgumentException("Invalid unicode escape")
                val hex = input.substring(pos, pos + 4)
                sb.append(hex.toInt(16).toChar())
                pos += 4
              }
              else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
            }
          }
          else -> sb.append(ch)
        }
      }
      throw IllegalArgumentException("Unterminated JSON string")
    }

    private fun readNumber(): Number {
      val start = pos
      if (peek() == '-') pos += 1
      while (pos < input.length && input[pos] in '0'..'9') pos += 1
      var isFloat = false
      if (pos < input.length && input[pos] == '.') {
        isFloat = true
        pos += 1
        while (pos < input.length && input[pos] in '0'..'9') pos += 1
      }
      if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
        isFloat = true
        pos += 1
        if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos += 1
        while (pos < input.length && input[pos] in '0'..'9') pos += 1
      }
      val raw = input.substring(start, pos)
      return if (isFloat) raw.toDouble() else raw.toLong()
    }

    private fun <T> expectLiteral(literal: String, value: T): T {
      if (!input.startsWith(literal, pos)) {
        throw IllegalArgumentException("Expected '$literal' at $pos")
      }
      pos += literal.length
      return value
    }

    private fun expectChar(expected: Char) {
      if (pos >= input.length || input[pos] != expected) {
        throw IllegalArgumentException("Expected '$expected' at $pos")
      }
      pos += 1
    }

    private fun peek(): Char? = if (pos < input.length) input[pos] else null

    private fun skipWhitespace() {
      while (pos < input.length && input[pos].isWhitespace()) {
        pos += 1
      }
    }
  }
}
