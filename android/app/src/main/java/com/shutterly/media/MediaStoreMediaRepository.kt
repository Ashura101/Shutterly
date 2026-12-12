package com.shutterly.media

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Abstraction for reading JPEG dimensions from disk (allows deterministic JVM testing). */
fun interface ImageDimensionsReader {
  fun readDimensions(file: File): Pair<Int, Int>?
}

internal object AndroidImageDimensionsReader : ImageDimensionsReader {
  override fun readDimensions(file: File): Pair<Int, Int>? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, options)
    return if (options.outWidth > 0 && options.outHeight > 0) {
      options.outWidth to options.outHeight
    } else {
      null
    }
  }
}

/** Factory creating Android [ContentValues] instances (injectable for JVM unit tests). */
fun interface ContentValuesFactory {
  fun create(): ContentValues
}

/**
 * [MediaRepository] backed by Android's [MediaStore.Images] via [ContentResolver]. Saves JPEG
 * captures into `Pictures/Shutterly` with preserved EXIF tags and generates a HUD thumbnail.
 */
class MediaStoreMediaRepository(
    contentResolver: ContentResolver? = null,
    private val exifPreserver: ExifMetadataPreserver = ExifMetadataPreserver(),
    private val thumbnailGenerator: ThumbnailGenerator,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    collectionUri: Uri? = null,
    private val dimensionsReader: ImageDimensionsReader = AndroidImageDimensionsReader,
    private val contentValuesFactory: ContentValuesFactory = ContentValuesFactory { ContentValues() },
    private val contentResolverProvider: () -> ContentResolver = {
      checkNotNull(contentResolver) { "ContentResolver must not be null" }
    },
    private val collectionUriProvider: () -> Uri = {
      collectionUri ?: MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    },
) : MediaRepository {

  constructor(
      context: Context,
      exifPreserver: ExifMetadataPreserver = ExifMetadataPreserver(),
      thumbnailGenerator: ThumbnailGenerator? = null,
  ) : this(
      contentResolver = null,
      exifPreserver = exifPreserver,
      thumbnailGenerator =
          thumbnailGenerator
              ?: FileThumbnailGenerator(
                  File(resolveSafeCacheDirPath(context), THUMBNAILS_DIR),
              ),
      contentResolverProvider = {
        (context.applicationContext ?: context).contentResolver
            ?: throw MediaStorageException("Android ContentResolver unavailable")
      },
  )

  override suspend fun saveCapturedPhoto(request: PhotoSaveRequest): SavedPhotoMedia =
      withContext(ioDispatcher) {
        val source = request.sourceFile
        if (!source.exists() || !source.isFile || source.length() <= 0L) {
          throw MediaStorageException("Captured photo source file is missing or empty: ${source.path}")
        }

        val displayName =
            request.displayName?.trim()?.takeIf(String::isNotEmpty)
                ?: generateDisplayName(request.capturedAtMs)
        val relativePath =
            request.relativePath.trim().trim('/').ifEmpty { PhotoSaveRequest.DEFAULT_PICTURES_RELATIVE_PATH }

        val resolvedDimensions =
            if (request.width > 0 && request.height > 0) {
              request.width to request.height
            } else {
              dimensionsReader.readDimensions(source) ?: (0 to 0)
            }

        val preservedExif =
            exifPreserver.enrichAndReadExif(
                file = source,
                fallback = request.fallbackExif,
                capturedAtMs = request.capturedAtMs,
                imageWidth = resolvedDimensions.first.takeIf { it > 0 },
                imageHeight = resolvedDimensions.second.takeIf { it > 0 },
            )

        val thumbnail =
            try {
              thumbnailGenerator.generateJpegThumbnail(
                  sourceFile = source,
                  displayName = displayName,
                  orientation = preservedExif.orientation,
              )
            } catch (t: Throwable) {
              Log.w(TAG, "Failed to generate photo thumbnail for $displayName", t)
              null
            }

        val fileSizeBytes = source.length()
        val resolvedContentResolver = contentResolverProvider()
        val targetCollectionUri = collectionUriProvider()
        val insertValues =
            buildInsertContentValues(
                displayName = displayName,
                mimeType = request.mimeType,
                relativePath = relativePath,
                capturedAtMs = request.capturedAtMs,
                fileSizeBytes = fileSizeBytes,
                width = resolvedDimensions.first,
                height = resolvedDimensions.second,
            )

        val insertedUri =
            resolvedContentResolver.insert(targetCollectionUri, insertValues)
                ?: throw MediaStorageException(
                    "ContentResolver.insert returned null for $displayName in $relativePath",
                )

        try {
          val outputStream =
              resolvedContentResolver.openOutputStream(insertedUri)
                  ?: throw MediaStorageException("Unable to open MediaStore output stream for $insertedUri")
          outputStream.use { out ->
            source.inputStream().use { input ->
              input.copyTo(out)
            }
            out.flush()
          }

          if (sdkInt >= Build.VERSION_CODES.Q) {
            val clearPending =
                contentValuesFactory.create().apply {
                  put(MediaStore.Images.Media.IS_PENDING, 0)
                }
            resolvedContentResolver.update(insertedUri, clearPending, null, null)
          }
        } catch (t: Throwable) {
          runCatching { resolvedContentResolver.delete(insertedUri, null, null) }
          if (t is MediaStorageException) {
            throw t
          }
          throw MediaStorageException("Failed writing captured JPEG to MediaStore ($insertedUri)", t)
        }

        SavedPhotoMedia(
            mediaUri = insertedUri.toString(),
            displayName = displayName,
            relativePath = relativePath,
            mimeType = request.mimeType,
            fileSizeBytes = fileSizeBytes,
            width = resolvedDimensions.first,
            height = resolvedDimensions.second,
            capturedAtMs = request.capturedAtMs,
            thumbnailUri = thumbnail?.uri,
            thumbnailWidth = thumbnail?.width ?: 0,
            thumbnailHeight = thumbnail?.height ?: 0,
            exif = preservedExif,
        )
      }

  private fun buildInsertContentValues(
      displayName: String,
      mimeType: String,
      relativePath: String,
      capturedAtMs: Long,
      fileSizeBytes: Long,
      width: Int,
      height: Int,
  ): ContentValues {
    val epochSeconds = capturedAtMs / 1000L
    return contentValuesFactory.create().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
      put(MediaStore.Images.Media.MIME_TYPE, mimeType)
      put(MediaStore.Images.Media.DATE_TAKEN, capturedAtMs)
      put(MediaStore.Images.Media.DATE_ADDED, epochSeconds)
      put(MediaStore.Images.Media.DATE_MODIFIED, epochSeconds)
      if (fileSizeBytes > 0L) {
        put(MediaStore.Images.Media.SIZE, fileSizeBytes)
      }
      if (width > 0) {
        put(MediaStore.Images.Media.WIDTH, width)
      }
      if (height > 0) {
        put(MediaStore.Images.Media.HEIGHT, height)
      }
      if (sdkInt >= Build.VERSION_CODES.Q) {
        put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
        put(MediaStore.Images.Media.IS_PENDING, 1)
      }
    }
  }

  companion object {
    private const val TAG = "ShutterlyMediaStore"
    private const val THUMBNAILS_DIR = "thumbnails"

    private fun resolveSafeCacheDirPath(context: Context): String {
      val appCtx = context.applicationContext ?: context
      val candidatePath = runCatching { appCtx.cacheDir?.path }.getOrNull()
      return if (!candidatePath.isNullOrEmpty()) {
        candidatePath
      } else {
        File(System.getProperty("java.io.tmpdir"), "shutterly_cache").absolutePath
      }
    }

    fun generateDisplayName(timestampMs: Long): String {
      val formatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
      return "SHT_${formatter.format(Date(timestampMs))}.jpg"
    }
  }
}
