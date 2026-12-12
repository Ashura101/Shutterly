package com.shutterly.media

/**
 * Storage contract consumed by `com.shutterly.camera` so capture pipelines persist photos
 * without knowing MediaStore, ContentResolver, or file-system implementation details.
 */
interface MediaRepository {
  /**
   * Preserves EXIF metadata, generates a HUD thumbnail, and writes the captured photo into
   * shared device storage (`Pictures/Shutterly`).
   */
  suspend fun saveCapturedPhoto(request: PhotoSaveRequest): SavedPhotoMedia
}
