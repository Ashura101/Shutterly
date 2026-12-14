package com.shutterly.guided

import com.shutterly.media.GuidedReference
import com.shutterly.media.GuidedSessionRepository
import com.shutterly.media.ReferenceAnalysisState
import com.shutterly.media.ReferenceSignature
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedReferencePreparationServiceTest {

  private fun reference(
      id: String = "ref_1",
      state: ReferenceAnalysisState = ReferenceAnalysisState.PENDING,
      signature: ReferenceSignature? = null,
  ): GuidedReference =
      GuidedReference(
          id = id,
          title = "Reference",
          imageUri = "file:///managed/$id/source.jpg",
          widthPx = 1000,
          heightPx = 1500,
          aspectRatio = 1000f / 1500f,
          analysisState = state,
          signature = signature,
          createdAtMs = 1L,
          updatedAtMs = 1L,
      )

  @Test
  fun `prepare runs reference analysis and returns refreshed persisted reference`() = runTest {
    val repository = mockk<GuidedSessionRepository>()
    val runner = mockk<GuidedReferenceAnalysisRunner>()
    val pending = reference()
    val signature = GuidedTestFixtures.referenceSignature()
    val ready =
        pending.copy(
            analysisState = ReferenceAnalysisState.READY,
            signature = signature,
            updatedAtMs = 2L,
        )
    val analysis = GuidedReferenceAnalysis("ref_1", ReferenceAnalysisState.READY, signature)

    coEvery { repository.getReference("ref_1") } returnsMany listOf(pending, ready)
    coEvery { runner.analyze(pending) } returns analysis

    val service = GuidedReferencePreparationService(repository, runner)
    val result = service.prepare("  ref_1  ")

    assertEquals(ready, result)
    coVerify(exactly = 2) { repository.getReference("ref_1") }
    coVerify(exactly = 1) { runner.analyze(pending) }
  }

  @Test
  fun `prepare propagates classified failures from persisted reference`() = runTest {
    val repository = mockk<GuidedSessionRepository>()
    val runner = mockk<GuidedReferenceAnalysisRunner>()
    val pending = reference()
    val failed =
        pending.copy(
            analysisState = ReferenceAnalysisState.FAILED,
            updatedAtMs = 2L,
        )
    coEvery { repository.getReference("ref_1") } returnsMany listOf(pending, failed)
    coEvery { runner.analyze(pending) } returns
        GuidedReferenceAnalysis("ref_1", ReferenceAnalysisState.FAILED, null, "no pose")

    val result = GuidedReferencePreparationService(repository, runner).prepare("ref_1")
    assertEquals(ReferenceAnalysisState.FAILED, result.analysisState)
  }

  @Test
  fun `prepare rejects blank, unknown, and unavailable references`() = runTest {
    val repository = mockk<GuidedSessionRepository>()
    val runner = mockk<GuidedReferenceAnalysisRunner>()
    val service = GuidedReferencePreparationService(repository, runner)

    assertTrue(runCatching { service.prepare("   ") }.exceptionOrNull() is IllegalArgumentException)

    coEvery { repository.getReference("missing") } returns null
    assertTrue(
        runCatching { service.prepare("missing") }.exceptionOrNull() is NoSuchElementException,
    )

    val pending = reference("ref_missing_file")
    coEvery { repository.getReference("ref_missing_file") } returns pending
    coEvery { runner.analyze(pending) } returns null
    assertTrue(
        runCatching { service.prepare("ref_missing_file") }.exceptionOrNull() is
            IllegalArgumentException,
    )
  }
}
