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
}
