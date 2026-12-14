package com.shutterly.guided

import com.shutterly.media.GuidedReference
import com.shutterly.media.ReferenceAnalysisState
import java.io.File
import java.net.URI

/**
 * Drives reference analysis and persistence without owning storage: callers pass a persistence
 * lambda (Phase D bridges it to `GuidedSessionRepository.updateReferenceAnalysis`). Handles the
 * Phase A → Phase B migration where already-imported references are `PENDING`/`UNSUPPORTED`.
 */
class GuidedReferenceAnalysisRunner(
    private val analyzer: GuidedReferenceAnalyzer,
    private val persist: suspend (GuidedReferenceAnalysis) -> Unit,
    private val maskFileResolver: (GuidedReference, File) -> File? = ::defaultMaskFile,
    private val imageFileResolver: (GuidedReference) -> File? = ::resolveImageFile,
) {

  /** Analyzes one managed reference and persists the outcome. Returns null for unresolvable URIs. */
  suspend fun analyze(reference: GuidedReference): GuidedReferenceAnalysis? {
    val imageFile = imageFileResolver(reference) ?: return null
    if (!imageFile.isFile) return null
    val analysis =
        analyzer.analyze(
            reference = reference,
            imageFile = imageFile,
            maskOutputFile = maskFileResolver(reference, imageFile),
        )
    persist(analysis)
    return analysis
  }

  /**
   * Re-runs analysis for references that were imported before the native CV backend existed.
   * Returns the number of successfully persisted analyses.
   */
  suspend fun reanalyzePending(references: List<GuidedReference>): Int =
      references
          .filter {
            it.analysisState == ReferenceAnalysisState.PENDING ||
                it.analysisState == ReferenceAnalysisState.UNSUPPORTED
          }
          .count { reference -> analyze(reference) != null }

  companion object {
    /** Managed references store the cutout next to the immutable copy (`references/<id>/`). */
    fun defaultMaskFile(reference: GuidedReference, imageFile: File): File? =
        imageFile.parentFile?.let { File(it, MediaPipeReferenceFeatureExtractor.MASK_FILE_NAME) }

    fun resolveImageFile(reference: GuidedReference): File? {
      val uri = reference.imageUri.trim()
      if (uri.isEmpty()) return null
      val parsed = runCatching { URI(uri) }.getOrNull()
      return when {
        parsed == null -> File(uri).takeIf { it.isAbsolute }
        parsed.scheme == null -> File(uri).takeIf { it.isAbsolute }
        parsed.scheme.equals("file", ignoreCase = true) ->
            runCatching { File(parsed) }.getOrNull()
        else -> null
      }
    }
  }
}
