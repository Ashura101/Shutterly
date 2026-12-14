package com.shutterly.guided

import android.content.Context
import com.shutterly.media.AndroidReferenceImageDecoder
import com.shutterly.media.GuidedReference
import com.shutterly.media.GuidedSessionRepository

/**
 * Wires offline reference analysis (MediaPipe Pose + face detection + person mask) to persistent
 * repository state. Imported references stay `PENDING` until [prepare] runs; originals are never
 * mutated because analysis reads only the app-managed copy.
 */
class GuidedReferencePreparationService(
    private val repository: GuidedSessionRepository,
    private val runner: GuidedReferenceAnalysisRunner,
) {

  constructor(context: Context, repository: GuidedSessionRepository) : this(
      repository = repository,
      runner =
          GuidedReferenceAnalysisRunner(
              analyzer =
                  GuidedReferenceAnalyzer(
                      imageDecoder = AndroidReferenceImageDecoder(),
                      featureExtractor =
                          MediaPipeReferenceFeatureExtractor(context.applicationContext),
                  ),
              persist = { analysis ->
                repository.updateReferenceAnalysis(
                    referenceId = analysis.referenceId,
                    state = analysis.state,
                    signature = analysis.signature,
                )
              },
          ),
  )

  /** Runs (or re-runs) reference analysis and returns the refreshed persisted reference. */
  suspend fun prepare(referenceId: String): GuidedReference {
    val normalizedId = referenceId.trim()
    require(normalizedId.isNotEmpty()) { "referenceId must not be blank." }
    val reference =
        repository.getReference(normalizedId)
            ?: throw NoSuchElementException("Reference '$normalizedId' was not found.")
    val analysis =
        runner.analyze(reference)
            ?: throw IllegalArgumentException(
                "Reference '$normalizedId' image is unavailable for analysis.",
            )
    return repository.getReference(analysis.referenceId)
        ?: throw NoSuchElementException(
            "Reference '${analysis.referenceId}' was removed during preparation.",
        )
  }
}
