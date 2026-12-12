package com.shutterly.media

/**
 * Storage contract consumed by `com.shutterly.camera` so capture pipelines persist photos and
 * videos without knowing MediaStore, ContentResolver, or file-system implementation details.
 */
interface MediaRepository {
  /**
   * Preserves EXIF metadata, generates a HUD thumbnail, and writes the captured photo into
   * shared device storage (`Pictures/Shutterly`).
   */
  suspend fun saveCapturedPhoto(request: PhotoSaveRequest): SavedPhotoMedia

  /**
   * Extracts a HUD video frame thumbnail and writes the recorded MP4 video into shared device
   * storage (`Movies/Shutterly`).
   */
  suspend fun saveRecordedVideo(request: VideoSaveRequest): SavedVideoMedia

  /** Deletes a previously persisted MediaStore entry by URI (used for atomic pair rollback). */
  suspend fun deleteSavedMedia(mediaUri: String): Boolean = false

  /**
   * Atomically persists a paired JPEG + RAW/DNG capture into `Pictures/Shutterly`, rolling back
   * the primary entry if persisting the secondary file fails.
   */
  suspend fun savePhotoPair(
      primaryRequest: PhotoSaveRequest,
      rawRequest: PhotoSaveRequest,
  ): Pair<SavedPhotoMedia, SavedPhotoMedia> {
    val primarySaved = saveCapturedPhoto(primaryRequest)
    return try {
      val rawSaved = saveCapturedPhoto(rawRequest)
      primarySaved to rawSaved
    } catch (t: Throwable) {
      runCatching { deleteSavedMedia(primarySaved.mediaUri) }
      throw t
    }
  }
}
