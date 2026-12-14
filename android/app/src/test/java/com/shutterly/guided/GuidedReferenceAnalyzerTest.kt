package com.shutterly.guided

import com.shutterly.media.GuidedReference
import com.shutterly.media.NormalizedRect
import com.shutterly.media.ReferenceAnalysisState
import com.shutterly.media.ReferenceImageDecoder
import com.shutterly.media.ReferenceImageDimensions
import com.shutterly.media.ReferenceSignature
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GuidedReferenceAnalyzerTest {

  @get:Rule val tempFolder = TemporaryFolder()

  private class FakeImageDecoder(var dimensions: ReferenceImageDimensions?) : ReferenceImageDecoder {
    override fun decodeDimensions(file: File): ReferenceImageDimensions? = dimensions
  }

  private class FakeFeatureExtractor(var result: ReferenceExtractionResult) :
      ReferenceFeatureExtractor {
    var lastRequest: ReferenceExtractionRequest? = null

    override suspend fun extract(request: ReferenceExtractionRequest): ReferenceExtractionResult {
      lastRequest = request
      return result
    }
  }

  private fun reference(): GuidedReference =
      GuidedReference(
          id = "ref_1",
          title = "Reference",
          imageUri = "file:///managed/ref_1/source.jpg",
          widthPx = 4000,
          heightPx = 3000,
          aspectRatio = 4f / 3f,
          createdAtMs = 1L,
          updatedAtMs = 1L,
      )

  @Test
  fun `unreadable reference images fail before invoking the extractor`() = runTest {
    val extractor = FakeFeatureExtractor(ReferenceExtractionResult.Failed("should not run"))
    val analyzer = GuidedReferenceAnalyzer(FakeImageDecoder(null), extractor)

    val analysis = analyzer.analyze(reference(), tempFolder.newFile("broken.jpg"))

    assertEquals(ReferenceAnalysisState.FAILED, analysis.state)
    assertNull(analysis.signature)
    assertTrue(analysis.failureReason!!.contains("decode"))
    assertNull(extractor.lastRequest)
  }

  @Test
  fun `pending extractor marks references unsupported and keeps them re-analyzable`() = runTest {
    val analyzer =
        GuidedReferenceAnalyzer(
            imageDecoder = FakeImageDecoder(ReferenceImageDimensions(4000, 3000)),
            featureExtractor = PendingReferenceFeatureExtractor(),
        )

    val analysis = analyzer.analyze(reference(), tempFolder.newFile("ref.jpg"))

    assertEquals(ReferenceAnalysisState.UNSUPPORTED, analysis.state)
    assertNull(analysis.signature)
    assertTrue(analysis.failureReason!!.contains("Phase B"))
  }

  @Test
  fun `extracted signatures with a usable torso frame make the reference ready`() = runTest {
    val signature =
        ReferenceSignature(
            landmarks = GuidedTestFixtures.standardPose(),
            faceBounds = NormalizedRect(0.4f, 0.2f, 0.6f, 0.4f),
            confidence = 0.9f,
        )
    val extractor = FakeFeatureExtractor(ReferenceExtractionResult.Extracted(signature))
    val imageFile = tempFolder.newFile("ref.jpg")
    val analyzer = GuidedReferenceAnalyzer(FakeImageDecoder(ReferenceImageDimensions(4000, 3000)), extractor)

    val analysis = analyzer.analyze(reference(), imageFile)

    assertEquals(ReferenceAnalysisState.READY, analysis.state)
    assertEquals(signature, analysis.signature)
    assertNull(analysis.failureReason)
    assertEquals("ref_1", extractor.lastRequest?.referenceId)
    assertEquals(imageFile, extractor.lastRequest?.imageFile)
  }

  @Test
  fun `extracted signatures missing shoulders or hips are rejected as failed`() = runTest {
    val missingHip =
        GuidedTestFixtures.withLandmark(
            GuidedTestFixtures.standardPose(),
            GuidedPoseLandmarks.LEFT_HIP,
            0.56f,
            0.60f,
            visibility = 0f,
        )
    val signature = ReferenceSignature(landmarks = missingHip, confidence = 0.8f)
    val extractor = FakeFeatureExtractor(ReferenceExtractionResult.Extracted(signature))
    val analyzer =
        GuidedReferenceAnalyzer(
            FakeImageDecoder(ReferenceImageDimensions(4000, 3000)),
            extractor,
        )

    val analysis = analyzer.analyze(reference(), tempFolder.newFile("portrait.jpg"))

    assertEquals(ReferenceAnalysisState.FAILED, analysis.state)
    assertNull(analysis.signature)
    assertTrue(analysis.failureReason!!.contains("shoulders"))
  }

  @Test
  fun `extractor failures are reported as failed analyses`() = runTest {
    val extractor = FakeFeatureExtractor(ReferenceExtractionResult.Failed("landmarker crashed"))
    val analyzer =
        GuidedReferenceAnalyzer(FakeImageDecoder(ReferenceImageDimensions(4000, 3000)), extractor)

    val analysis = analyzer.analyze(reference(), tempFolder.newFile("ref.jpg"))

    assertEquals(ReferenceAnalysisState.FAILED, analysis.state)
    assertEquals("landmarker crashed", analysis.failureReason)
  }
}
