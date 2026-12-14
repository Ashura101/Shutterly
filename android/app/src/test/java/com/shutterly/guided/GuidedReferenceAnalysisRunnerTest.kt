package com.shutterly.guided

import com.shutterly.media.GuidedReference
import com.shutterly.media.ReferenceAnalysisState
import com.shutterly.media.ReferenceImageDecoder
import com.shutterly.media.ReferenceImageDimensions
import com.shutterly.media.ReferenceSignature
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GuidedReferenceAnalysisRunnerTest {

  @get:Rule val tempFolder = TemporaryFolder()

  private class FakeDecoder : ReferenceImageDecoder {
    override fun decodeDimensions(file: File): ReferenceImageDimensions? =
        ReferenceImageDimensions(4000, 3000)
  }

  private class FakeExtractor : ReferenceFeatureExtractor {
    val requests = mutableListOf<ReferenceExtractionRequest>()

    override suspend fun extract(request: ReferenceExtractionRequest): ReferenceExtractionResult {
      requests.add(request)
      return ReferenceExtractionResult.Extracted(
          ReferenceSignature(landmarks = GuidedTestFixtures.standardPose(), confidence = 0.8f),
      )
    }
  }

  private fun reference(
      id: String,
      imageFile: File,
      state: ReferenceAnalysisState = ReferenceAnalysisState.PENDING,
  ): GuidedReference =
      GuidedReference(
          id = id,
          title = id,
          imageUri = imageFile.toURI().toString(),
          widthPx = 4000,
          heightPx = 3000,
          aspectRatio = 4f / 3f,
          analysisState = state,
          createdAtMs = 1L,
          updatedAtMs = 1L,
      )

  private fun referenceDir(id: String): File =
      tempFolder.newFolder("references", id).also { it.mkdirs() }

  @Test
  fun `reanalyzePending only retries pending and unsupported references`() = runTest {
    val extractor = FakeExtractor()
    val analyzer = GuidedReferenceAnalyzer(FakeDecoder(), extractor)
    val persisted = mutableListOf<String>()
    val runner =
        GuidedReferenceAnalysisRunner(
            analyzer = analyzer,
            persist = { analysis -> persisted.add(analysis.state.name) },
        )

    val pendingFile = File(referenceDir("ref_pending"), "source.jpg").apply { writeText("a") }
    val unsupportedFile =
        File(referenceDir("ref_unsupported"), "source.jpg").apply { writeText("b") }
    val readyFile = File(referenceDir("ref_ready"), "source.jpg").apply { writeText("c") }

    val count =
        runner.reanalyzePending(
            listOf(
                reference("ref_pending", pendingFile),
                reference("ref_unsupported", unsupportedFile, ReferenceAnalysisState.UNSUPPORTED),
                reference("ref_ready", readyFile, ReferenceAnalysisState.READY),
            ),
        )

    assertEquals(2, count)
    assertEquals(listOf("READY", "READY"), persisted)
    assertEquals(2, extractor.requests.size)
    assertEquals(setOf("ref_pending", "ref_unsupported"), extractor.requests.map { it.referenceId }.toSet())
  }

  @Test
  fun `unresolvable or missing managed images are skipped without persisting`() = runTest {
    val persisted = mutableListOf<GuidedReferenceAnalysis>()
    val runner =
        GuidedReferenceAnalysisRunner(
            analyzer = GuidedReferenceAnalyzer(FakeDecoder(), FakeExtractor()),
            persist = { persisted.add(it) },
        )

    val missing =
        GuidedReference(
            id = "ref_missing",
            title = "missing",
            imageUri = "content://media/external/images/1",
            widthPx = 1,
            heightPx = 1,
            aspectRatio = 1f,
            createdAtMs = 1L,
            updatedAtMs = 1L,
        )

    assertNull(runner.analyze(missing))
    assertTrue(persisted.isEmpty())
  }

  @Test
  fun `person mask is written beside the managed reference copy by default`() {
    val referenceDir = referenceDir("ref_mask")
    val imageFile = File(referenceDir, "source.jpg")
    val reference = reference("ref_mask", imageFile)

    val mask = GuidedReferenceAnalysisRunner.defaultMaskFile(reference, imageFile)
    assertNotNull(mask)
    assertEquals("person_mask.png", mask!!.name)
    assertEquals(referenceDir, mask.parentFile)
  }
}
