package com.shutterly.media

import java.io.File

/** Lifecycle of a reference photo's pose/framing signature extraction. */
enum class ReferenceAnalysisState {
  /** Imported, not yet analyzed. */
  PENDING,
  /** Signature extracted and cached; guided matching can run. */
  READY,
  /** No CV backend available yet (Phase B MediaPipe/ML Kit integration). */
  UNSUPPORTED,
  /** Analysis ran but failed (unreadable image, inference error). */
  FAILED,
}

/** Normalized (0..1) body/face landmark emitted by the guided CV engine. */
data class NormalizedLandmark(
    val x: Float,
    val y: Float,
    val z: Float? = null,
    val visibility: Float? = null,
)

/** Normalized (0..1) rectangle in image space. */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
  val width: Float
    get() = (right - left).coerceAtLeast(0f)

  val height: Float
    get() = (bottom - top).coerceAtLeast(0f)
}

/**
 * Cached reference pose/framing signature. Pure data so it can be persisted as JSON and compared
 * inside `com.shutterly.guided` without depending on inference-library types.
 */
data class ReferenceSignature(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val landmarks: List<NormalizedLandmark> = emptyList(),
    val faceBounds: NormalizedRect? = null,
    val bodyBounds: NormalizedRect? = null,
    val personMaskUri: String? = null,
    val confidence: Float = 0f,
) {
  companion object {
    const val CURRENT_SCHEMA_VERSION = 1
  }
}

/** Persisted reference photo with an immutable app-managed copy of the user's original. */
data class GuidedReference(
    val id: String,
    val title: String,
    val imageUri: String,
    val thumbnailUri: String? = null,
    val widthPx: Int,
    val heightPx: Int,
    val aspectRatio: Float,
    val sourceDisplayName: String? = null,
    val sourceUri: String? = null,
    val tags: List<String> = emptyList(),
    val analysisState: ReferenceAnalysisState = ReferenceAnalysisState.PENDING,
    val signature: ReferenceSignature? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

/** Single captured attempt within a guided shooting session. */
data class GuidedAttempt(
    val attemptId: String,
    val mediaUri: String,
    val capturedAtMs: Long,
    val matchScore: Float? = null,
    val autoCaptured: Boolean = false,
    val lensFacing: String = LENS_FACING_BACK,
    /** Reference active when this attempt was captured (null for legacy attempts). */
    val referenceId: String? = null,
) {
  companion object {
    const val LENS_FACING_BACK = "BACK"
    const val LENS_FACING_FRONT = "FRONT"
  }
}

/** Multi-attempt guided shooting session bound to one or more references. */
data class GuidedSession(
    val id: String,
    val title: String,
    val referenceIds: List<String>,
    val activeReferenceId: String? = null,
    val attempts: List<GuidedAttempt> = emptyList(),
    val status: GuidedSessionStatus = GuidedSessionStatus.ACTIVE,
    val startedAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long? = null,
)

enum class GuidedSessionStatus {
  ACTIVE,
  COMPLETED,
  ARCHIVED,
}

/** Request to copy a user-selected reference photo into app-managed storage. */
data class ImportGuidedReferenceRequest(
    val sourceFile: File,
    val title: String? = null,
    val sourceUri: String? = null,
    val tags: List<String> = emptyList(),
    /** Original display name when [sourceFile] is a staged copy with a synthetic name. */
    val displayName: String? = null,
)

/** Request metadata for streaming a picked (`content://`) reference photo into managed storage. */
data class ImportGuidedReferenceStreamRequest(
    val sourceDisplayName: String,
    val title: String? = null,
    val sourceUri: String? = null,
    val tags: List<String> = emptyList(),
)

/** Result of copying a reference photo into immutable app-managed storage. */
data class StoredReferenceImage(
    val imageUri: String,
    val thumbnailUri: String? = null,
    val widthPx: Int,
    val heightPx: Int,
    val aspectRatio: Float,
)

/** Request to open a guided shooting session. */
data class CreateGuidedSessionRequest(
    val referenceIds: List<String>,
    val title: String? = null,
    val activeReferenceId: String? = null,
)

/** Request to record a captured attempt against a guided session. */
data class RecordGuidedAttemptRequest(
    val sessionId: String,
    val mediaUri: String,
    val capturedAtMs: Long = System.currentTimeMillis(),
    val matchScore: Float? = null,
    val autoCaptured: Boolean = false,
    val lensFacing: String = GuidedAttempt.LENS_FACING_BACK,
    val attemptId: String? = null,
    val referenceId: String? = null,
)
