package com.shutterly.guided

import com.shutterly.media.GuidedReference
import com.shutterly.media.ReferenceAnalysisState
import com.shutterly.media.ReferenceImageDecoder
import com.shutterly.media.ReferenceSignature
import java.io.File

/** Input for reference pose/framing signature extraction. */
data class ReferenceExtractionRequest(
    val referenceId: String,
    val imageFile: File,
    /** Optional destination for the person-only cutout PNG (alpha mask). */
    val maskOutputFile: File? = null,
)

/** Outcome of running the CV backend against a reference photo. */
sealed interface ReferenceExtractionResult {
  data class Extracted(val signature: ReferenceSignature) : ReferenceExtractionResult

  /** No CV backend is wired yet; the reference stays analyzable and is retried later. */
  data class Unsupported(val reason: String) : ReferenceExtractionResult

  data class Failed(val reason: String) : ReferenceExtractionResult
}

/**
 * Contract for the offline reference analyzer swapped in during Phase B (MediaPipe Tasks Vision /
 * ML Kit). Implementations live entirely in `com.shutterly.guided` and must never cross the JS
 * bridge with pixels — only the resulting [ReferenceSignature] is persisted.
 */
interface ReferenceFeatureExtractor {
  suspend fun extract(request: ReferenceExtractionRequest): ReferenceExtractionResult
}

/**
 * Phase A placeholder: confirms the pipeline is wired without pulling MediaPipe/ML Kit
 * dependencies or model assets into the build ahead of Phase B.
 */
class PendingReferenceFeatureExtractor : ReferenceFeatureExtractor {
  override suspend fun extract(request: ReferenceExtractionRequest): ReferenceExtractionResult =
      ReferenceExtractionResult.Unsupported(
          reason = "Reference pose extraction lands in Phase B (MediaPipe/ML Kit).",
      )
}

/** Classified analyzer outcome, ready to persist via `GuidedSessionRepository`. */
data class GuidedReferenceAnalysis(
    val referenceId: String,
    val state: ReferenceAnalysisState,
    val signature: ReferenceSignature? = null,
    val failureReason: String? = null,
)

/**
 * Decodes a managed reference copy and runs [featureExtractor] over it. Pure classification only:
 * callers persist the outcome with `GuidedSessionRepository.updateReferenceAnalysis`, which keeps
 * this class unit-testable and keeps storage concerns inside `com.shutterly.media`.
 */
class GuidedReferenceAnalyzer(
    private val imageDecoder: ReferenceImageDecoder,
    private val featureExtractor: ReferenceFeatureExtractor,
) {
  suspend fun analyze(
      reference: GuidedReference,
      imageFile: File,
      maskOutputFile: File? = null,
  ): GuidedReferenceAnalysis {
    if (imageDecoder.decodeDimensions(imageFile) == null) {
      return GuidedReferenceAnalysis(
          referenceId = reference.id,
          state = ReferenceAnalysisState.FAILED,
          failureReason = "Reference image could not be decoded.",
      )
    }

    return when (val result = featureExtractor.extract(
        ReferenceExtractionRequest(reference.id, imageFile, maskOutputFile),
    )) {
      is ReferenceExtractionResult.Extracted -> {
        if (GuidedPoseMath.normalize(result.signature.landmarks) == null) {
          GuidedReferenceAnalysis(
              referenceId = reference.id,
              state = ReferenceAnalysisState.FAILED,
              failureReason =
                  "Reference pose is missing visible shoulders or hips and cannot be matched.",
          )
        } else {
          GuidedReferenceAnalysis(
              referenceId = reference.id,
              state = ReferenceAnalysisState.READY,
              signature = result.signature,
          )
        }
      }
      is ReferenceExtractionResult.Unsupported ->
          GuidedReferenceAnalysis(
              referenceId = reference.id,
              state = ReferenceAnalysisState.UNSUPPORTED,
              failureReason = result.reason,
          )
      is ReferenceExtractionResult.Failed ->
          GuidedReferenceAnalysis(
              referenceId = reference.id,
              state = ReferenceAnalysisState.FAILED,
              failureReason = result.reason,
          )
    }
  }
}
