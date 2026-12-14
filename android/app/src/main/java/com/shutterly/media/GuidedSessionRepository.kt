package com.shutterly.media

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Persistence contract for guided references and multi-attempt shooting sessions. */
interface GuidedSessionRepository {
  val referencesFlow: Flow<List<GuidedReference>>
  val sessionsFlow: Flow<List<GuidedSession>>

  suspend fun listReferences(): List<GuidedReference>

  suspend fun getReference(referenceId: String): GuidedReference?

  suspend fun importReference(request: ImportGuidedReferenceRequest): GuidedReference

  /**
   * Imports a reference photo from a stream (e.g. an Android Photo Picker `content://` URI) by
   * staging a temporary copy before handing it to [GuidedReferenceStorage]. The stream is consumed
   * and closed; the original user media is never mutated.
   */
  suspend fun importReference(
      inputStream: InputStream,
      request: ImportGuidedReferenceStreamRequest,
  ): GuidedReference

  suspend fun renameReference(referenceId: String, newTitle: String): GuidedReference

  suspend fun updateReferenceTags(referenceId: String, tags: List<String>): GuidedReference

  suspend fun updateReferenceAnalysis(
      referenceId: String,
      state: ReferenceAnalysisState,
      signature: ReferenceSignature? = null,
  ): GuidedReference

  suspend fun deleteReference(referenceId: String): Boolean

  suspend fun listSessions(): List<GuidedSession>

  suspend fun getSession(sessionId: String): GuidedSession?

  suspend fun createSession(request: CreateGuidedSessionRequest): GuidedSession

  suspend fun selectActiveReference(sessionId: String, referenceId: String): GuidedSession

  suspend fun recordAttempt(request: RecordGuidedAttemptRequest): GuidedSession

  suspend fun removeAttempt(sessionId: String, attemptId: String): GuidedSession

  suspend fun completeSession(sessionId: String): GuidedSession

  suspend fun deleteSession(sessionId: String): Boolean
}

private val Context.guidedSessionDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "shutterly_guided_sessions")

/**
 * DataStore JSON-persisted implementation of [GuidedSessionRepository].
 *
 * References and sessions are small, bounded collections (tens of records) with no relational
 * query needs, so a single JSON document per collection keeps Phase A free of Room/KSP build
 * churn while remaining fully JVM-testable. Media bytes live on disk via [GuidedReferenceStorage];
 * this store only holds metadata and cached signatures.
 */
class DataStoreGuidedSessionRepository(
    private val dataStore: DataStore<Preferences>,
    private val referenceStorage: GuidedReferenceStorage,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val stagingDir: File =
        File(System.getProperty("java.io.tmpdir") ?: ".", "shutterly_guided_imports"),
) : GuidedSessionRepository {

  constructor(context: Context) : this(
      context.applicationContext.guidedSessionDataStore,
      FileGuidedReferenceStorage(File(context.applicationContext.filesDir, "guided")),
      stagingDir = File(context.applicationContext.cacheDir, "guided_imports"),
  )

  private val idSeq = AtomicLong(0L)

  override val referencesFlow: Flow<List<GuidedReference>> =
      dataStore.data
          .catch { exception ->
            if (exception is IOException) {
              emit(emptyPreferences())
            } else {
              throw exception
            }
          }
          .map { prefs -> GuidedSessionJsonCodec.decodeReferences(prefs[KEY_REFERENCES_JSON]) }

  override val sessionsFlow: Flow<List<GuidedSession>> =
      dataStore.data
          .catch { exception ->
            if (exception is IOException) {
              emit(emptyPreferences())
            } else {
              throw exception
            }
          }
          .map { prefs -> GuidedSessionJsonCodec.decodeSessions(prefs[KEY_SESSIONS_JSON]) }

  override suspend fun listReferences(): List<GuidedReference> = referencesFlow.first()

  override suspend fun getReference(referenceId: String): GuidedReference? {
    val normalizedId = referenceId.trim()
    if (normalizedId.isEmpty()) return null
    return listReferences().firstOrNull { it.id == normalizedId }
  }

  override suspend fun importReference(
      request: ImportGuidedReferenceRequest,
  ): GuidedReference {
    val nowMs = clockMs()
    val sourceDisplayName =
        request.displayName?.trim()?.takeIf(String::isNotBlank)
            ?: request.sourceFile.name.takeIf(String::isNotBlank)
    val title =
        normalizeTitle(request.title ?: defaultReferenceTitle(sourceDisplayName ?: "reference"))
    val tags = normalizeTags(request.tags)
    val referenceId = "ref_${nowMs}_${idSeq.incrementAndGet()}"
    val stored =
        referenceStorage.importReference(
            sourceFile = request.sourceFile,
            referenceId = referenceId,
            title = title,
        )

    try {
      var savedReference: GuidedReference? = null
      dataStore.edit { prefs ->
        val current =
            GuidedSessionJsonCodec.decodeReferences(prefs[KEY_REFERENCES_JSON]).toMutableList()
        val reference =
            GuidedReference(
                id = referenceId,
                title = title,
                imageUri = stored.imageUri,
                thumbnailUri = stored.thumbnailUri,
                widthPx = stored.widthPx,
                heightPx = stored.heightPx,
                aspectRatio = stored.aspectRatio,
                sourceDisplayName = sourceDisplayName,
                sourceUri = request.sourceUri,
                tags = tags,
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
            )
        current.add(0, reference)
        savedReference = reference
        prefs[KEY_REFERENCES_JSON] = GuidedSessionJsonCodec.encodeReferences(current)
      }
      return checkNotNull(savedReference) { "Reference import did not persist." }
    } catch (throwable: Throwable) {
      // Never leave an orphaned managed copy behind if metadata persistence fails.
      runCatching { referenceStorage.deleteReference(referenceId) }
      throw throwable
    }
  }

  override suspend fun importReference(
      inputStream: InputStream,
      request: ImportGuidedReferenceStreamRequest,
  ): GuidedReference {
    val displayName = request.sourceDisplayName.trim().ifEmpty { DEFAULT_STAGED_DISPLAY_NAME }
    val extension =
        displayName.substringAfterLast('.', "")
            .trim()
            .lowercase()
            .filter { it.isLetterOrDigit() }
            .take(MAX_STAGED_EXTENSION_LENGTH)
            .ifEmpty { DEFAULT_STAGED_EXTENSION }
    val stagedFile =
        try {
          if (!stagingDir.exists() && !stagingDir.mkdirs()) {
            throw MediaStorageException("Unable to prepare reference staging directory.")
          }
          File.createTempFile("guided_import_", ".$extension", stagingDir)
        } catch (exception: IOException) {
          throw MediaStorageException("Unable to stage reference import.", exception)
        }

    try {
      inputStream.use { input ->
        stagedFile.outputStream().use { output -> input.copyTo(output) }
      }
      return importReference(
          ImportGuidedReferenceRequest(
              sourceFile = stagedFile,
              title = request.title,
              sourceUri = request.sourceUri,
              tags = request.tags,
              displayName = displayName,
          ),
      )
    } finally {
      stagedFile.delete()
    }
  }

  override suspend fun renameReference(
      referenceId: String,
      newTitle: String,
  ): GuidedReference {
    val title = normalizeTitle(newTitle)
    return updateReference(referenceId) { reference, _ -> reference.copy(title = title) }
  }

  override suspend fun updateReferenceTags(
      referenceId: String,
      tags: List<String>,
  ): GuidedReference {
    val normalizedTags = normalizeTags(tags)
    return updateReference(referenceId) { reference, _ ->
      reference.copy(tags = normalizedTags)
    }
  }

  override suspend fun updateReferenceAnalysis(
      referenceId: String,
      state: ReferenceAnalysisState,
      signature: ReferenceSignature?,
  ): GuidedReference {
    when (state) {
      ReferenceAnalysisState.READY ->
          requireNotNull(signature) { "READY references require an extracted signature." }
      ReferenceAnalysisState.PENDING, ReferenceAnalysisState.UNSUPPORTED ->
          require(signature == null) { "$state references must not carry a signature." }
      ReferenceAnalysisState.FAILED ->
          require(signature == null) { "FAILED references must not carry a signature." }
    }
    return updateReference(referenceId) { reference, _ ->
      reference.copy(analysisState = state, signature = signature)
    }
  }

  override suspend fun deleteReference(referenceId: String): Boolean {
    val normalizedId = referenceId.trim()
    if (normalizedId.isEmpty()) return false
    var removed = false

    dataStore.edit { prefs ->
      val references =
          GuidedSessionJsonCodec.decodeReferences(prefs[KEY_REFERENCES_JSON]).toMutableList()
      removed = references.removeAll { it.id == normalizedId }
      if (!removed) return@edit

      prefs[KEY_REFERENCES_JSON] = GuidedSessionJsonCodec.encodeReferences(references)

      val nowMs = clockMs()
      val sessions = GuidedSessionJsonCodec.decodeSessions(prefs[KEY_SESSIONS_JSON])
      val updatedSessions =
          sessions.map { session ->
            if (normalizedId !in session.referenceIds) {
              session
            } else {
              val remainingIds = session.referenceIds - normalizedId
              session.copy(
                  referenceIds = remainingIds,
                  activeReferenceId =
                      if (session.activeReferenceId == normalizedId) remainingIds.firstOrNull()
                      else session.activeReferenceId,
                  updatedAtMs = nowMs,
              )
            }
          }
      prefs[KEY_SESSIONS_JSON] = GuidedSessionJsonCodec.encodeSessions(updatedSessions)
    }

    if (removed) runCatching { referenceStorage.deleteReference(normalizedId) }
    return removed
  }

  override suspend fun listSessions(): List<GuidedSession> = sessionsFlow.first()

  override suspend fun getSession(sessionId: String): GuidedSession? {
    val normalizedId = sessionId.trim()
    if (normalizedId.isEmpty()) return null
    return listSessions().firstOrNull { it.id == normalizedId }
  }

  override suspend fun createSession(request: CreateGuidedSessionRequest): GuidedSession {
    val referenceIds = normalizeReferenceIds(request.referenceIds)
    require(referenceIds.isNotEmpty()) { "A guided session requires at least one reference." }
    val activeReferenceId =
        request.activeReferenceId?.trim()?.takeIf(String::isNotEmpty) ?: referenceIds.first()
    require(activeReferenceId in referenceIds) {
      "Active reference '$activeReferenceId' must belong to the session."
    }
    val nowMs = clockMs()
    var savedSession: GuidedSession? = null

    dataStore.edit { prefs ->
      val knownReferenceIds =
          GuidedSessionJsonCodec.decodeReferences(prefs[KEY_REFERENCES_JSON])
              .mapTo(mutableSetOf()) { it.id }
      val unknownIds = referenceIds.filterNot { it in knownReferenceIds }
      require(unknownIds.isEmpty()) { "Unknown reference ids: ${unknownIds.joinToString()}" }

      val current =
          GuidedSessionJsonCodec.decodeSessions(prefs[KEY_SESSIONS_JSON]).toMutableList()
      val session =
          GuidedSession(
              id = "session_${nowMs}_${idSeq.incrementAndGet()}",
              title = normalizeTitle(request.title ?: DEFAULT_SESSION_TITLE),
              referenceIds = referenceIds,
              activeReferenceId = activeReferenceId,
              startedAtMs = nowMs,
              updatedAtMs = nowMs,
          )
      current.add(0, session)
      savedSession = session
      prefs[KEY_SESSIONS_JSON] = GuidedSessionJsonCodec.encodeSessions(current)
    }

    return checkNotNull(savedSession) { "Guided session did not persist." }
  }

  override suspend fun selectActiveReference(
      sessionId: String,
      referenceId: String,
  ): GuidedSession {
    val normalizedReferenceId = referenceId.trim()
    require(normalizedReferenceId.isNotEmpty()) { "Reference id must not be blank." }
    val knownReference = getReference(normalizedReferenceId)
    require(knownReference != null) { "Reference '$normalizedReferenceId' was not found." }
    return updateSession(sessionId) { session, _ ->
      val referenceIds =
          if (normalizedReferenceId in session.referenceIds) {
            session.referenceIds
          } else {
            // A reference imported while the session is live can be selected immediately; bind it
            // into the session history so attempts/codec round-trips keep the relationship.
            session.referenceIds + normalizedReferenceId
          }
      session.copy(
          referenceIds = referenceIds,
          activeReferenceId = normalizedReferenceId,
      )
    }
  }

  override suspend fun recordAttempt(
      request: RecordGuidedAttemptRequest,
  ): GuidedSession {
    val mediaUri = request.mediaUri.trim()
    require(mediaUri.isNotEmpty()) { "Attempt media URI must not be blank." }
    val matchScore = request.matchScore?.coerceIn(0f, 1f)
    val lensFacing =
        if (request.lensFacing.trim().equals(GuidedAttempt.LENS_FACING_FRONT, true)) {
          GuidedAttempt.LENS_FACING_FRONT
        } else {
          GuidedAttempt.LENS_FACING_BACK
        }
    val suppliedAttemptId = request.attemptId?.trim()?.takeIf(String::isNotEmpty)

    return updateSession(request.sessionId) { session, nowMs ->
      check(session.status == GuidedSessionStatus.ACTIVE) {
        "Session '${session.id}' is ${session.status} and cannot accept attempts."
      }
      val attemptId = suppliedAttemptId ?: "attempt_${nowMs}_${idSeq.incrementAndGet()}"
      require(session.attempts.none { it.attemptId == attemptId }) {
        "Attempt '$attemptId' already exists in session '${session.id}'."
      }
      val referenceId = request.referenceId?.trim()?.takeIf { it.isNotEmpty() }
      session.copy(
          attempts =
              session.attempts +
                  GuidedAttempt(
                      attemptId = attemptId,
                      mediaUri = mediaUri,
                      capturedAtMs = request.capturedAtMs,
                      matchScore = matchScore,
                      autoCaptured = request.autoCaptured,
                      lensFacing = lensFacing,
                      referenceId = referenceId,
                  ),
      )
    }
  }

  override suspend fun removeAttempt(
      sessionId: String,
      attemptId: String,
  ): GuidedSession {
    val normalizedAttemptId = attemptId.trim()
    require(normalizedAttemptId.isNotEmpty()) { "Attempt id must not be blank." }
    return updateSession(sessionId) { session, _ ->
      session.copy(attempts = session.attempts.filterNot { it.attemptId == normalizedAttemptId })
    }
  }

  override suspend fun completeSession(sessionId: String): GuidedSession =
      updateSession(sessionId) { session, nowMs ->
        if (session.status != GuidedSessionStatus.ACTIVE) {
          session
        } else {
          session.copy(status = GuidedSessionStatus.COMPLETED, completedAtMs = nowMs)
        }
      }

  override suspend fun deleteSession(sessionId: String): Boolean {
    val normalizedId = sessionId.trim()
    if (normalizedId.isEmpty()) return false
    var removed = false

    dataStore.edit { prefs ->
      val current =
          GuidedSessionJsonCodec.decodeSessions(prefs[KEY_SESSIONS_JSON]).toMutableList()
      removed = current.removeAll { it.id == normalizedId }
      if (removed) {
        prefs[KEY_SESSIONS_JSON] = GuidedSessionJsonCodec.encodeSessions(current)
      }
    }

    return removed
  }

  private suspend fun updateReference(
      referenceId: String,
      transform: (GuidedReference, Long) -> GuidedReference,
  ): GuidedReference {
    val normalizedId = referenceId.trim()
    require(normalizedId.isNotEmpty()) { "Reference id must not be blank." }
    var updatedReference: GuidedReference? = null

    dataStore.edit { prefs ->
      val current =
          GuidedSessionJsonCodec.decodeReferences(prefs[KEY_REFERENCES_JSON]).toMutableList()
      val index = current.indexOfFirst { it.id == normalizedId }
      if (index < 0) {
        throw NoSuchElementException("Reference '$normalizedId' was not found.")
      }
      val nowMs = clockMs()
      val updated = transform(current[index], nowMs).copy(updatedAtMs = nowMs)
      current[index] = updated
      updatedReference = updated
      prefs[KEY_REFERENCES_JSON] = GuidedSessionJsonCodec.encodeReferences(current)
    }

    return checkNotNull(updatedReference) { "Reference '$normalizedId' did not persist." }
  }

  private suspend fun updateSession(
      sessionId: String,
      transform: (GuidedSession, Long) -> GuidedSession,
  ): GuidedSession {
    val normalizedId = sessionId.trim()
    require(normalizedId.isNotEmpty()) { "Session id must not be blank." }
    var updatedSession: GuidedSession? = null

    dataStore.edit { prefs ->
      val current =
          GuidedSessionJsonCodec.decodeSessions(prefs[KEY_SESSIONS_JSON]).toMutableList()
      val index = current.indexOfFirst { it.id == normalizedId }
      if (index < 0) {
        throw NoSuchElementException("Guided session '$normalizedId' was not found.")
      }
      val nowMs = clockMs()
      val updated = transform(current[index], nowMs).copy(updatedAtMs = nowMs)
      current[index] = updated
      updatedSession = updated
      prefs[KEY_SESSIONS_JSON] = GuidedSessionJsonCodec.encodeSessions(current)
    }

    return checkNotNull(updatedSession) { "Guided session '$normalizedId' did not persist." }
  }

  private fun normalizeTitle(rawTitle: String): String {
    val trimmed = rawTitle.trim()
    require(trimmed.isNotEmpty()) { "Title must not be blank." }
    return trimmed.take(MAX_TITLE_LENGTH)
  }

  private fun defaultReferenceTitle(displayName: String): String {
    val base = displayName.substringBeforeLast('.').trim()
    return base.ifEmpty { DEFAULT_REFERENCE_TITLE }
  }

  private fun normalizeReferenceIds(ids: List<String>): List<String> =
      ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

  private fun normalizeTags(tags: List<String>): List<String> =
      tags.map { it.trim() }
          .filter { it.isNotEmpty() }
          .map { it.take(MAX_TAG_LENGTH) }
          .distinctBy { it.lowercase() }
          .take(MAX_TAGS)

  companion object {
    const val MAX_TITLE_LENGTH = 64
    const val MAX_TAGS = 8
    const val MAX_TAG_LENGTH = 24
    const val DEFAULT_REFERENCE_TITLE = "Reference"
    const val DEFAULT_SESSION_TITLE = "Guided session"
    private const val DEFAULT_STAGED_DISPLAY_NAME = "reference.jpg"
    private const val DEFAULT_STAGED_EXTENSION = "jpg"
    private const val MAX_STAGED_EXTENSION_LENGTH = 5

    private val KEY_REFERENCES_JSON = stringPreferencesKey("guided_references_json_v1")
    private val KEY_SESSIONS_JSON = stringPreferencesKey("guided_sessions_json_v1")

    @Volatile private var instance: DataStoreGuidedSessionRepository? = null

    fun getInstance(context: Context): DataStoreGuidedSessionRepository =
        instance
            ?: synchronized(this) {
              instance
                  ?: DataStoreGuidedSessionRepository(context.applicationContext).also {
                    instance = it
                  }
            }
  }
}
