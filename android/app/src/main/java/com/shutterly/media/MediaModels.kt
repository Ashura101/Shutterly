package com.shutterly.media

import java.io.File
import java.io.IOException

/** Optional sensor/device EXIF attributes used to enrich JPEG files missing HAL tags. */
data class CapturedPhotoExifMetadata(
    val orientation: Int? = null,
    val timestampMs: Long? = null,
    val focalLengthMm: Float? = null,
    val apertureFNumber: Float? = null,
    val iso: Int? = null,
    val exposureTimeNs: Long? = null,
    val make: String? = null,
    val model: String? = null,
    val lensModel: String? = null,
    val software: String? = null,
)

/** Normalized EXIF summary read back from a saved JPEG capture. */
data class PreservedExifMetadata(
    val orientation: Int,
    val rotationDegrees: Int,
    val dateTimeOriginal: String? = null,
    val focalLengthMm: Double? = null,
    val apertureFNumber: Double? = null,
    val iso: Int? = null,
    val exposureTimeSec: Double? = null,
    val make: String? = null,
    val model: String? = null,
    val lensModel: String? = null,
    val software: String? = null,
)

/** Input payload for persisting a captured still photo to MediaStore. */
data class PhotoSaveRequest(
    val sourceFile: File,
    val displayName: String? = null,
    val capturedAtMs: Long = System.currentTimeMillis(),
    val relativePath: String = DEFAULT_PICTURES_RELATIVE_PATH,
    val mimeType: String = MIME_TYPE_JPEG,
    val width: Int = 0,
    val height: Int = 0,
    val fallbackExif: CapturedPhotoExifMetadata? = null,
) {
  companion object {
    const val DEFAULT_PICTURES_RELATIVE_PATH = "Pictures/Shutterly"
    const val MIME_TYPE_JPEG = "image/jpeg"
  }
}

/** Generated JPEG thumbnail artifact for immediate camera HUD display. */
data class ThumbnailResult(
    val uri: String,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
)

/** Metadata returned after persisting a photo into MediaStore and generating a HUD thumbnail. */
data class SavedPhotoMedia(
    val mediaUri: String,
    val displayName: String,
    val relativePath: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val capturedAtMs: Long,
    val thumbnailUri: String?,
    val thumbnailWidth: Int,
    val thumbnailHeight: Int,
    val exif: PreservedExifMetadata,
)

/** Thrown when persisting media to MediaStore or local storage fails. */
class MediaStorageException(message: String, cause: Throwable? = null) :
    IOException(message, cause)
