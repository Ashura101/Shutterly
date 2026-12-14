package com.shutterly.media

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class GuidedSessionRepositoryTest {

  @get:Rule val tempFolder = TemporaryFolder()

  private class FakeReferenceStorage : GuidedReferenceStorage {
    val imports = mutableListOf<Triple<String, File, String>>()
    val deletions = mutableListOf<String>()
    var importFailure: Throwable? = null
    var lastSourceFile: File? = null
    var lastSourceBytes: ByteArray? = null

    override suspend fun importReference(
        sourceFile: File,
        referenceId: String,
        title: String,
    ): StoredReferenceImage {
      importFailure?.let { throw it }
      lastSourceFile = sourceFile
      lastSourceBytes = sourceFile.readBytes()
      imports += Triple(referenceId, sourceFile, title)
      return StoredReferenceImage(
          imageUri = "file:///managed/$referenceId/source.jpg",
          thumbnailUri = "file:///managed/$referenceId/thumb.jpg",
          widthPx = 4032,
          heightPx = 3024,
          aspectRatio = 4032f / 3024f,
      )
    }

    override suspend fun deleteReference(referenceId: String) {
      deletions += referenceId
    }
  }

  private class Clock(var nowMs: Long = 1_000L) {
    fun read(): Long = nowMs
  }

  private class Harness(
      val repository: DataStoreGuidedSessionRepository,
      val storage: FakeReferenceStorage,
      val clock: Clock,
      val dataStore: DataStore<Preferences>,
  )

  private fun TestScope.newHarness(
      storage: FakeReferenceStorage = FakeReferenceStorage(),
      stagingDir: File = File(tempFolder.root, "guided_staging"),
  ): Harness {
    val prefsFile = File(tempFolder.root, "guided.preferences_pb")
    val dataStore =
        PreferenceDataStoreFactory.create(
            scope = TestScope(StandardTestDispatcher(testScheduler) + Job()),
        ) {
          prefsFile
        }
    val clock = Clock()
    return Harness(
        repository =
            DataStoreGuidedSessionRepository(
                dataStore = dataStore,
                referenceStorage = storage,
                clockMs = clock::read,
                stagingDir = stagingDir,
            ),
        storage = storage,
        clock = clock,
        dataStore = dataStore,
    )
  }

  private fun newSourceFile(name: String = "beach.jpg"): File =
      tempFolder.newFile(name).apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

  @Test
  fun `importReference persists managed copy metadata and leaves the source untouched`() = runTest {
    val harness = newHarness()
    val source = newSourceFile()
    val originalBytes = source.readBytes()

    val imported =
        harness.repository.importReference(
            ImportGuidedReferenceRequest(
                sourceFile = source,
                sourceUri = "content://media/external/images/42",
                tags = listOf(" Travel ", "travel", "SUNSET"),
            ),
        )

    assertTrue(imported.id.startsWith("ref_"))
    assertEquals("beach", imported.title)
    assertEquals("file:///managed/${imported.id}/source.jpg", imported.imageUri)
    assertEquals("file:///managed/${imported.id}/thumb.jpg", imported.thumbnailUri)
    assertEquals(4032, imported.widthPx)
    assertEquals(3024, imported.heightPx)
    assertEquals(4032f / 3024f, imported.aspectRatio, 0.0001f)
    assertEquals("content://media/external/images/42", imported.sourceUri)
    assertEquals("beach.jpg", imported.sourceDisplayName)
    assertEquals(listOf("Travel", "SUNSET"), imported.tags)
    assertEquals(ReferenceAnalysisState.PENDING, imported.analysisState)
    assertNull(imported.signature)
    assertEquals(1, harness.repository.listReferences().size)
    assertEquals(1, harness.storage.imports.size)
    assertArrayEquals(originalBytes, source.readBytes())
  }

  @Test
  fun `importReference falls back to a default title and drops blank tags`() = runTest {
    val harness = newHarness()
    val source = newSourceFile(".jpg")

    val imported =
        harness.repository.importReference(
            ImportGuidedReferenceRequest(sourceFile = source, tags = listOf("  ", "")),
        )

    assertEquals(DataStoreGuidedSessionRepository.DEFAULT_REFERENCE_TITLE, imported.title)
    assertTrue(imported.tags.isEmpty())
  }

  @Test
  fun `importReference from stream stages bytes, keeps display name, and cleans up staging`() =
      runTest {
        val storage = FakeReferenceStorage()
        val stagingDir = File(tempFolder.root, "staging")
        val harness = newHarness(storage, stagingDir)
        val bytes = byteArrayOf(9, 8, 7, 6)

        val imported =
            harness.repository.importReference(
                ByteArrayInputStream(bytes),
                ImportGuidedReferenceStreamRequest(
                    sourceDisplayName = "IMG_0042.HEIC",
                    title = "Studio",
                    sourceUri = "content://media/picker/42",
                    tags = listOf(" Portrait "),
                ),
            )

        assertEquals("Studio", imported.title)
        assertEquals("IMG_0042.HEIC", imported.sourceDisplayName)
        assertEquals("content://media/picker/42", imported.sourceUri)
        assertEquals(listOf("Portrait"), imported.tags)
        assertEquals("file:///managed/${imported.id}/source.jpg", imported.imageUri)
        assertArrayEquals(bytes, storage.lastSourceBytes)
        val staged = storage.lastSourceFile
        assertNotNull(staged)
        assertTrue(staged!!.name.endsWith(".heic"))
        assertFalse("staging file should be deleted", staged.exists())
        assertEquals(1, harness.repository.listReferences().size)
      }

  @Test
  fun `importReference from stream derives default title from display name`() = runTest {
    val storage = FakeReferenceStorage()
    val harness = newHarness(storage)

    val imported =
        harness.repository.importReference(
            ByteArrayInputStream(byteArrayOf(1, 2)),
            ImportGuidedReferenceStreamRequest(sourceDisplayName = "Vacation.png"),
        )

    assertEquals("Vacation", imported.title)
    assertEquals("Vacation.png", imported.sourceDisplayName)
    assertTrue(storage.lastSourceFile!!.name.endsWith(".png"))
    assertFalse(storage.lastSourceFile!!.exists())
  }

  @Test
  fun `importReference surfaces storage failures without persisting metadata`() = runTest {
    val storage =
        FakeReferenceStorage().apply { importFailure = MediaStorageException("copy failed") }
    val harness = newHarness(storage)
    val source = newSourceFile()

    val error =
        runCatching {
              harness.repository.importReference(ImportGuidedReferenceRequest(sourceFile = source))
            }
            .exceptionOrNull()

    assertTrue(error is MediaStorageException)
    assertTrue(harness.repository.listReferences().isEmpty())
  }

  @Test
  fun `renameReference trims input, bumps updatedAtMs, and rejects blank or unknown ids`() = runTest {
    val harness = newHarness()
    val imported =
        harness.repository.importReference(
            ImportGuidedReferenceRequest(sourceFile = newSourceFile(), title = "Tokyo")
        )

    harness.clock.nowMs = 2_500L
    val renamed = harness.repository.renameReference(imported.id, "  Tokyo Night  ")
    assertEquals("Tokyo Night", renamed.title)
    assertEquals(2_500L, renamed.updatedAtMs)
    assertEquals(imported.createdAtMs, renamed.createdAtMs)

    val blankError =
        runCatching { harness.repository.renameReference(imported.id, "   ") }.exceptionOrNull()
    assertTrue(blankError is IllegalArgumentException)

    val unknownError =
        runCatching { harness.repository.renameReference("ref_missing", "Nope") }
            .exceptionOrNull()
    assertTrue(unknownError is NoSuchElementException)
  }

  @Test
  fun `updateReferenceTags dedupes case-insensitively and caps tag count and length`() = runTest {
    val harness = newHarness()
    val imported =
        harness.repository.importReference(
            ImportGuidedReferenceRequest(sourceFile = newSourceFile())
        )

    val tags =
        listOf(" Portrait ", "portrait", "a".repeat(40)) +
            (1..10).map { "tag$it" }
    val updated = harness.repository.updateReferenceTags(imported.id, tags)

    assertEquals(DataStoreGuidedSessionRepository.MAX_TAGS, updated.tags.size)
    assertEquals("Portrait", updated.tags.first())
    assertEquals(DataStoreGuidedSessionRepository.MAX_TAG_LENGTH, updated.tags[1].length)
    assertEquals("tag6", updated.tags.last())
  }

  @Test
  fun `updateReferenceAnalysis requires signatures only for READY references`() = runTest {
    val harness = newHarness()
    val imported =
        harness.repository.importReference(
            ImportGuidedReferenceRequest(sourceFile = newSourceFile())
        )
    val signature =
        ReferenceSignature(
            landmarks =
                listOf(
                    NormalizedLandmark(x = 0.5f, y = 0.4f, z = 0.1f, visibility = 0.95f),
                    NormalizedLandmark(x = 0.51f, y = 0.42f),
                ),
            faceBounds = NormalizedRect(left = 0.4f, top = 0.2f, right = 0.6f, bottom = 0.4f),
            bodyBounds = NormalizedRect(left = 0.3f, top = 0.1f, right = 0.7f, bottom = 0.9f),
            confidence = 0.82f,
        )

    val ready = harness.repository.updateReferenceAnalysis(imported.id, ReferenceAnalysisState.READY, signature)
    assertEquals(ReferenceAnalysisState.READY, ready.analysisState)
    assertEquals(signature, ready.signature)

    val missingSignature =
        runCatching {
              harness.repository.updateReferenceAnalysis(imported.id, ReferenceAnalysisState.READY)
            }
            .exceptionOrNull()
    assertTrue(missingSignature is IllegalArgumentException)

    val unsupported =
        harness.repository.updateReferenceAnalysis(imported.id, ReferenceAnalysisState.UNSUPPORTED)
    assertEquals(ReferenceAnalysisState.UNSUPPORTED, unsupported.analysisState)
    assertNull(unsupported.signature)

    val failed = harness.repository.updateReferenceAnalysis(imported.id, ReferenceAnalysisState.FAILED)
    assertEquals(ReferenceAnalysisState.FAILED, failed.analysisState)
    assertNull(failed.signature)
  }

  @Test
  fun `deleteReference detaches it from sessions and deletes only the managed copy`() = runTest {
    val harness = newHarness()
    val imported =
        harness.repository.importReference(
            ImportGuidedReferenceRequest(sourceFile = newSourceFile())
        )
    val session =
        harness.repository.createSession(
            CreateGuidedSessionRequest(referenceIds = listOf(imported.id))
        )

    harness.clock.nowMs = 9_000L
    assertTrue(harness.repository.deleteReference(imported.id))
    assertFalse(harness.repository.deleteReference(imported.id))
    assertEquals(listOf(imported.id), harness.storage.deletions)

    val updatedSession = harness.repository.getSession(session.id)
    assertNotNull(updatedSession)
    assertTrue(updatedSession!!.referenceIds.isEmpty())
    assertNull(updatedSession.activeReferenceId)
    assertEquals(9_000L, updatedSession.updatedAtMs)
  }

  @Test
  fun `createSession validates references, defaults the active reference, and dedupes ids`() =
      runTest {
        val harness = newHarness()
        val first =
            harness.repository.importReference(
                ImportGuidedReferenceRequest(sourceFile = newSourceFile("a.jpg"), title = "A")
            )
        val second =
            harness.repository.importReference(
                ImportGuidedReferenceRequest(sourceFile = newSourceFile("b.jpg"), title = "B")
            )

        val session =
            harness.repository.createSession(
                CreateGuidedSessionRequest(
                    referenceIds = listOf(first.id, " ${first.id} ", second.id),
                )
            )
        assertEquals(listOf(first.id, second.id), session.referenceIds)
        assertEquals(first.id, session.activeReferenceId)
        assertEquals(DataStoreGuidedSessionRepository.DEFAULT_SESSION_TITLE, session.title)
        assertEquals(GuidedSessionStatus.ACTIVE, session.status)

        val unknownReference =
            runCatching {
                  harness.repository.createSession(
                      CreateGuidedSessionRequest(referenceIds = listOf("ref_missing"))
                  )
                }
                .exceptionOrNull()
        assertTrue(unknownReference is IllegalArgumentException)

        val contradictoryActive =
            runCatching {
                  harness.repository.createSession(
                      CreateGuidedSessionRequest(
                          referenceIds = listOf(first.id),
                          activeReferenceId = second.id,
                      )
                  )
                }
                .exceptionOrNull()
        assertTrue(contradictoryActive is IllegalArgumentException)

        val emptyReferences =
            runCatching {
                  harness.repository.createSession(
                      CreateGuidedSessionRequest(referenceIds = emptyList())
                  )
                }
                .exceptionOrNull()
        assertTrue(emptyReferences is IllegalArgumentException)
      }

  @Test
  fun `selectActiveReference accepts session references and binds newly imported references`() =
      runTest {
        val harness = newHarness()
        val first =
            harness.repository.importReference(
                ImportGuidedReferenceRequest(sourceFile = newSourceFile("a.jpg"))
            )
        val second =
            harness.repository.importReference(
                ImportGuidedReferenceRequest(sourceFile = newSourceFile("b.jpg"))
            )
        val session =
            harness.repository.createSession(
                CreateGuidedSessionRequest(referenceIds = listOf(first.id, second.id))
            )

        val selected = harness.repository.selectActiveReference(session.id, " ${second.id} ")
        assertEquals(second.id, selected.activeReferenceId)

        val importedLater =
            harness.repository.importReference(
                ImportGuidedReferenceRequest(sourceFile = newSourceFile("c.jpg"))
            )
        val switched = harness.repository.selectActiveReference(session.id, importedLater.id)
        assertEquals(importedLater.id, switched.activeReferenceId)
        assertEquals(listOf(first.id, second.id, importedLater.id), switched.referenceIds)

        val error =
            runCatching { harness.repository.selectActiveReference(session.id, "ref_foreign") }
                .exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
      }

  @Test
  fun `recordAttempt clamps scores, normalizes lens facing, and blocks completed sessions`() =
      runTest {
        val harness = newHarness()
        val reference =
            harness.repository.importReference(
                ImportGuidedReferenceRequest(sourceFile = newSourceFile())
            )
        val session =
            harness.repository.createSession(
                CreateGuidedSessionRequest(referenceIds = listOf(reference.id))
            )

        val firstAttempt =
            harness.repository.recordAttempt(
                RecordGuidedAttemptRequest(
                    sessionId = session.id,
                    mediaUri = " content://media/1 ",
                    matchScore = 1.7f,
                    autoCaptured = true,
                    lensFacing = "front",
                    referenceId = " ${reference.id} ",
                )
            )
        val attempt = firstAttempt.attempts.single()
        assertEquals("content://media/1", attempt.mediaUri)
        assertEquals(reference.id, attempt.referenceId)
        assertEquals(1f, attempt.matchScore!!, 0f)
        assertEquals(GuidedAttempt.LENS_FACING_FRONT, attempt.lensFacing)
        assertTrue(attempt.autoCaptured)

        val secondAttempt =
            harness.repository.recordAttempt(
                RecordGuidedAttemptRequest(
                    sessionId = session.id,
                    mediaUri = "content://media/2",
                    matchScore = -0.4f,
                    attemptId = "attempt_manual_1",
                )
            )
        assertEquals(2, secondAttempt.attempts.size)
        assertEquals(0f, secondAttempt.attempts.last().matchScore!!, 0f)
        assertEquals("attempt_manual_1", secondAttempt.attempts.last().attemptId)

        val duplicateAttempt =
            runCatching {
                  harness.repository.recordAttempt(
                      RecordGuidedAttemptRequest(
                          sessionId = session.id,
                          mediaUri = "content://media/3",
                          attemptId = "attempt_manual_1",
                      )
                  )
                }
                .exceptionOrNull()
        assertTrue(duplicateAttempt is IllegalArgumentException)

        val completed = harness.repository.completeSession(session.id)
        assertEquals(GuidedSessionStatus.COMPLETED, completed.status)
        assertNotNull(completed.completedAtMs)

        val rejectedAfterCompletion =
            runCatching {
                  harness.repository.recordAttempt(
                      RecordGuidedAttemptRequest(
                          sessionId = session.id,
                          mediaUri = "content://media/4",
                      )
                  )
                }
                .exceptionOrNull()
        assertTrue(rejectedAfterCompletion is IllegalStateException)

        val completedAgain = harness.repository.completeSession(session.id)
        assertEquals(completed.completedAtMs, completedAgain.completedAtMs)
      }

  @Test
  fun `removeAttempt and deleteSession update persisted state`() = runTest {
    val harness = newHarness()
    val reference =
        harness.repository.importReference(
            ImportGuidedReferenceRequest(sourceFile = newSourceFile())
        )
    val session =
        harness.repository.createSession(
            CreateGuidedSessionRequest(referenceIds = listOf(reference.id))
        )
    val withAttempt =
        harness.repository.recordAttempt(
            RecordGuidedAttemptRequest(sessionId = session.id, mediaUri = "content://media/1")
        )

    val withoutAttempt =
        harness.repository.removeAttempt(withAttempt.id, withAttempt.attempts.single().attemptId)
    assertTrue(withoutAttempt.attempts.isEmpty())

    assertTrue(harness.repository.deleteSession(session.id))
    assertFalse(harness.repository.deleteSession(session.id))
    assertTrue(harness.repository.listSessions().isEmpty())
    assertEquals(1, harness.repository.listReferences().size)
  }

  @Test
  fun `state survives repository reloads on the same DataStore`() = runTest {
    val harness = newHarness()
    val reference =
        harness.repository.importReference(
            ImportGuidedReferenceRequest(sourceFile = newSourceFile(), title = "Rooftop")
        )
    val session =
        harness.repository.createSession(
            CreateGuidedSessionRequest(referenceIds = listOf(reference.id))
        )
    harness.repository.recordAttempt(
        RecordGuidedAttemptRequest(sessionId = session.id, mediaUri = "content://media/1")
    )

    val reloaded =
        DataStoreGuidedSessionRepository(harness.dataStore, harness.storage, harness.clock::read)

    assertEquals("Rooftop", reloaded.getReference(reference.id)?.title)
    assertEquals(1, reloaded.getSession(session.id)?.attempts?.size)
    assertEquals(session.referenceIds, reloaded.getSession(session.id)?.referenceIds)
  }

  @Test
  fun `codec round-trips signatures and rejects corrupted payloads`() {
    val signature =
        ReferenceSignature(
            landmarks =
                listOf(
                    NormalizedLandmark(0.25f, 0.5f, z = -0.1f, visibility = 0.99f),
                    NormalizedLandmark(0.75f, 0.5f),
                ),
            faceBounds = NormalizedRect(0.4f, 0.2f, 0.6f, 0.4f),
            personMaskUri = "file:///managed/ref_1/mask.png",
            confidence = 0.75f,
        )
    val reference =
        GuidedReference(
            id = "ref_1",
            title = "Rain \"Neon\" \\ Alley\n2x",
            imageUri = "file:///managed/ref_1/source.jpg",
            thumbnailUri = null,
            widthPx = 4000,
            heightPx = 3000,
            aspectRatio = 4f / 3f,
            sourceDisplayName = "IMG_0001.jpg",
            sourceUri = "content://media/1",
            tags = listOf("night", "neon"),
            analysisState = ReferenceAnalysisState.READY,
            signature = signature,
            createdAtMs = 10L,
            updatedAtMs = 20L,
        )
    val session =
        GuidedSession(
            id = "session_1",
            title = "Night shoot",
            referenceIds = listOf("ref_1"),
            activeReferenceId = "ref_1",
            attempts =
                listOf(
                    GuidedAttempt(
                        attemptId = "attempt_1",
                        mediaUri = "content://media/2",
                        capturedAtMs = 30L,
                        matchScore = 0.63f,
                        autoCaptured = true,
                        lensFacing = GuidedAttempt.LENS_FACING_FRONT,
                        referenceId = "ref_1",
                    )
                ),
            startedAtMs = 15L,
            updatedAtMs = 31L,
        )

    val decodedReferences =
        GuidedSessionJsonCodec.decodeReferences(
            GuidedSessionJsonCodec.encodeReferences(listOf(reference))
        )
    assertEquals(1, decodedReferences.size)
    assertEquals(reference, decodedReferences.single())

    val decodedSessions =
        GuidedSessionJsonCodec.decodeSessions(
            GuidedSessionJsonCodec.encodeSessions(listOf(session))
        )
    assertEquals(listOf(session), decodedSessions)

    assertTrue(GuidedSessionJsonCodec.decodeReferences("{\"references\": [broken").isEmpty())
    assertTrue(GuidedSessionJsonCodec.decodeReferences(null).isEmpty())
    assertTrue(GuidedSessionJsonCodec.decodeSessions("not json at all").isEmpty())
  }

  @Test
  fun `codec degrades READY references without usable signatures to PENDING`() {
    fun rawReference(signatureJson: String): String =
        "{\"version\":1,\"references\":[{\"id\":\"ref_1\",\"title\":\"Ref\"," +
            "\"imageUri\":\"file:///ref.jpg\",\"widthPx\":100,\"heightPx\":200," +
            "\"aspectRatio\":0.5,\"analysisState\":\"READY\",\"signature\":$signatureJson," +
            "\"createdAtMs\":1,\"updatedAtMs\":1}]}"

    listOf("null", "{}", "{\"landmarks\":\"not-a-list\"}").forEach { signatureJson ->
      val decoded = GuidedSessionJsonCodec.decodeReferences(rawReference(signatureJson)).single()
      assertEquals(signatureJson, ReferenceAnalysisState.PENDING, decoded.analysisState)
      assertNull(signatureJson, decoded.signature)
    }
  }
}
