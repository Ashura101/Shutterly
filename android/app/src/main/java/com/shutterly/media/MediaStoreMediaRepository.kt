package com.shutterly.media

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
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
    if (options.outWidth > 0 && options.outHeight > 0) {
      return options.outWidth to options.outHeight
    }
    val exifDims =
        runCatching {
              val exif = ExifInterface(file.absolutePath)
              val w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
              val h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
              if (w > 0 && h > 0) w to h else null
            }
            .getOrNull()
    if (exifDims != null) {
      return exifDims
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      return runCatching {
            var dims: Pair<Int, Int>? = null
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
              dims = info.size.width to info.size.height
              decoder.setTargetSize(1, 1)
            }.recycle()
            dims
          }
          .getOrNull()
    }
    return null
  }
}

/** Video track metadata extracted from an MP4 file. */
data class VideoFileMetadata(
    val width: Int,
    val height: Int,
    val durationMs: Long,
)

/** Abstraction for reading MP4 dimensions and duration (allows deterministic JVM testing). */
fun interface VideoMetadataReader {
  fun readMetadata(file: File): VideoFileMetadata?
}

internal object AndroidVideoMetadataReader : VideoMetadataReader {
  override fun readMetadata(file: File): VideoFileMetadata? {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      val rawW =
          retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
              ?: 0
      val rawH =
          retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
              ?: 0
      val rotation =
          retriever
              .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
              ?.toIntOrNull() ?: 0
      val durationMs =
          retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
              ?: 0L
      val swapsAxes = rotation == 90 || rotation == 270
      val width = if (swapsAxes) rawH else rawW
      val height = if (swapsAxes) rawW else rawH
      VideoFileMetadata(
          width = width.coerceAtLeast(0),
          height = height.coerceAtLeast(0),
          durationMs = durationMs.coerceAtLeast(0L),
      )
    } catch (_: Throwable) {
      null
    } finally {
      runCatching { retriever.release() }
    }
  }
}

/** Factory creating Android [ContentValues] instances (injectable for JVM unit tests). */
fun interface ContentValuesFactory {
  fun create(): ContentValues
}

/**
 * [MediaRepository] backed by Android's [MediaStore.Images] and [MediaStore.Video] via
 * [ContentResolver]. Saves JPEG captures into `Pictures/Shutterly` with preserved EXIF tags and
 * MP4 recordings into `Movies/Shutterly`, generating HUD thumbnails for both.
 */
class MediaStoreMediaRepository(
    contentResolver: ContentResolver? = null,
    private val exifPreserver: ExifMetadataPreserver = ExifMetadataPreserver(),
    private val thumbnailGenerator: ThumbnailGenerator,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    collectionUri: Uri? = null,
    videoCollectionUri: Uri? = null,
    private val dimensionsReader: ImageDimensionsReader = AndroidImageDimensionsReader,
    private val videoMetadataReader: VideoMetadataReader = AndroidVideoMetadataReader,
    private val contentValuesFactory: ContentValuesFactory = ContentValuesFactory { ContentValues() },
    private val contentResolverProvider: () -> ContentResolver = {
      checkNotNull(contentResolver) { "ContentResolver must not be null" }
    },
    private val collectionUriProvider: () -> Uri = {
      collectionUri ?: MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    },
    private val videoCollectionUriProvider: () -> Uri = {
      videoCollectionUri ?: MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    },
    private val uriParser: (String) -> Uri? = { raw -> runCatching { Uri.parse(raw) }.getOrNull() },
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
                ?: generateDisplayName(request.capturedAtMs, request.mimeType)
        val relativePath =
            request.relativePath.trim().trim('/').ifEmpty { PhotoSaveRequest.DEFAULT_PICTURES_RELATIVE_PATH }

        val resolvedDimensions =
            if (request.width > 0 && request.height > 0) {
              request.width to request.height
            } else {
              dimensionsReader.readDimensions(source) ?: (0 to 0)
            }

        val allowExifWrite = isExifWritableMimeType(request.mimeType)
        val preservedExif =
            exifPreserver.enrichAndReadExif(
                file = source,
                fallback = request.fallbackExif,
                capturedAtMs = request.capturedAtMs,
                imageWidth = resolvedDimensions.first.takeIf { it > 0 },
                imageHeight = resolvedDimensions.second.takeIf { it > 0 },
                allowWrite = allowExifWrite,
            )

        val thumbnail =
            if (request.generateThumbnail) {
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
            } else {
              null
            }

        val fileSizeBytes = source.length()
        val insertValues =
            buildImageInsertContentValues(
                displayName = displayName,
                mimeType = request.mimeType,
                relativePath = relativePath,
                capturedAtMs = request.capturedAtMs,
                fileSizeBytes = fileSizeBytes,
                width = resolvedDimensions.first,
                height = resolvedDimensions.second,
            )

        val insertedUri =
            writeFileToMediaStore(
                source = source,
                displayName = displayName,
                relativePath = relativePath,
                collectionUri = collectionUriProvider(),
                insertValues = insertValues,
                isPendingColumn = MediaStore.Images.Media.IS_PENDING,
                mediaLabel = mediaLabelForMimeType(request.mimeType),
            )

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
            captureGroupId = request.captureGroupId,
        )
      }

  override suspend fun deleteSavedMedia(mediaUri: String): Boolean =
      withContext(ioDispatcher) {
        val parsed = uriParser(mediaUri) ?: return@withContext false
        runCatching { contentResolverProvider().delete(parsed, null, null) > 0 }.getOrDefault(false)
      }

  override suspend fun saveRecordedVideo(request: VideoSaveRequest): SavedVideoMedia =
      withContext(ioDispatcher) {
        val source = request.sourceFile
        if (!source.exists() || !source.isFile || source.length() <= 0L) {
          throw MediaStorageException("Recorded video source file is missing or empty: ${source.path}")
        }

        val displayName =
            request.displayName?.trim()?.takeIf(String::isNotEmpty)
                ?: generateVideoDisplayName(request.recordedAtMs)
        val relativePath =
            request.relativePath.trim().trim('/').ifEmpty {
              VideoSaveRequest.DEFAULT_MOVIES_RELATIVE_PATH
            }

        val probedMetadata =
            if (request.width <= 0 || request.height <= 0 || request.durationMs <= 0L) {
              videoMetadataReader.readMetadata(source)
            } else {
              null
            }
        val resolvedWidth =
            if (request.width > 0) request.width else (probedMetadata?.width ?: 0)
        val resolvedHeight =
            if (request.height > 0) request.height else (probedMetadata?.height ?: 0)
        val resolvedDurationMs =
            if (request.durationMs > 0L) request.durationMs else (probedMetadata?.durationMs ?: 0L)

        val thumbnail =
            try {
              thumbnailGenerator.generateVideoThumbnail(
                  sourceFile = source,
                  displayName = displayName,
              )
            } catch (t: Throwable) {
              Log.w(TAG, "Failed to generate video thumbnail for $displayName", t)
              null
            }

        val fileSizeBytes = source.length()
        val insertValues =
            buildVideoInsertContentValues(
                displayName = displayName,
                mimeType = request.mimeType,
                relativePath = relativePath,
                recordedAtMs = request.recordedAtMs,
                fileSizeBytes = fileSizeBytes,
                durationMs = resolvedDurationMs,
                width = resolvedWidth,
                height = resolvedHeight,
            )

        val insertedUri =
            writeFileToMediaStore(
                source = source,
                displayName = displayName,
                relativePath = relativePath,
                collectionUri = videoCollectionUriProvider(),
                insertValues = insertValues,
                isPendingColumn = MediaStore.Video.Media.IS_PENDING,
                mediaLabel = "MP4",
            )

        SavedVideoMedia(
            mediaUri = insertedUri.toString(),
            displayName = displayName,
            relativePath = relativePath,
            mimeType = request.mimeType,
            fileSizeBytes = fileSizeBytes,
            width = resolvedWidth,
            height = resolvedHeight,
            durationMs = resolvedDurationMs,
            hasAudio = request.hasAudio,
            recordedAtMs = request.recordedAtMs,
            thumbnailUri = thumbnail?.uri,
            thumbnailWidth = thumbnail?.width ?: 0,
            thumbnailHeight = thumbnail?.height ?: 0,
        )
      }

  private fun writeFileToMediaStore(
      source: File,
      displayName: String,
      relativePath: String,
      collectionUri: Uri,
      insertValues: ContentValues,
      isPendingColumn: String,
      mediaLabel: String,
  ): Uri {
    val resolvedContentResolver = contentResolverProvider()
    val insertedUri =
        resolvedContentResolver.insert(collectionUri, insertValues)
            ?: throw MediaStorageException(
                "ContentResolver.insert returned null for $displayName in $relativePath",
            )

    try {
      val outputStream =
          resolvedContentResolver.openOutputStream(insertedUri)
              ?: throw MediaStorageException(
                  "Unable to open MediaStore output stream for $insertedUri",
              )
      outputStream.use { out ->
        source.inputStream().use { input ->
          input.copyTo(out)
        }
        out.flush()
      }

      if (sdkInt >= Build.VERSION_CODES.Q) {
        val clearPending =
            contentValuesFactory.create().apply {
              put(isPendingColumn, 0)
            }
        resolvedContentResolver.update(insertedUri, clearPending, null, null)
      }
    } catch (t: Throwable) {
      runCatching { resolvedContentResolver.delete(insertedUri, null, null) }
      if (t is MediaStorageException) {
        throw t
      }
      throw MediaStorageException("Failed writing $mediaLabel to MediaStore ($insertedUri)", t)
    }

    return insertedUri
  }

  private fun buildImageInsertContentValues(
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

  private fun buildVideoInsertContentValues(
      displayName: String,
      mimeType: String,
      relativePath: String,
      recordedAtMs: Long,
      fileSizeBytes: Long,
      durationMs: Long,
      width: Int,
      height: Int,
  ): ContentValues {
    val epochSeconds = recordedAtMs / 1000L
    return contentValuesFactory.create().apply {
      put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
      put(MediaStore.Video.Media.MIME_TYPE, mimeType)
      put(MediaStore.Video.Media.DATE_TAKEN, recordedAtMs)
      put(MediaStore.Video.Media.DATE_ADDED, epochSeconds)
      put(MediaStore.Video.Media.DATE_MODIFIED, epochSeconds)
      if (fileSizeBytes > 0L) {
        put(MediaStore.Video.Media.SIZE, fileSizeBytes)
      }
      if (durationMs > 0L) {
        put(MediaStore.Video.Media.DURATION, durationMs)
      }
      if (width > 0) {
        put(MediaStore.Video.Media.WIDTH, width)
      }
      if (height > 0) {
        put(MediaStore.Video.Media.HEIGHT, height)
      }
      if (sdkInt >= Build.VERSION_CODES.Q) {
        put(MediaStore.Video.Media.RELATIVE_PATH, relativePath)
        put(MediaStore.Video.Media.IS_PENDING, 1)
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

    fun generateDisplayName(
        timestampMs: Long,
        mimeType: String = PhotoSaveRequest.MIME_TYPE_JPEG,
    ): String {
      val formatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
      val ext =
          when (mimeType.trim().lowercase()) {
            PhotoSaveRequest.MIME_TYPE_DNG -> "dng"
            PhotoSaveRequest.MIME_TYPE_HEIC, "image/heif" -> "heic"
            else -> "jpg"
          }
      return "SHT_${formatter.format(Date(timestampMs))}.$ext"
    }

    fun isExifWritableMimeType(mimeType: String): Boolean {
      val normalized = mimeType.trim().lowercase()
      return normalized == PhotoSaveRequest.MIME_TYPE_JPEG ||
          normalized == "image/png" ||
          normalized == "image/webp"
    }

    private fun mediaLabelForMimeType(mimeType: String): String =
        when (mimeType.trim().lowercase()) {
          PhotoSaveRequest.MIME_TYPE_DNG -> "DNG"
          PhotoSaveRequest.MIME_TYPE_HEIC, "image/heif" -> "HEIC"
          else -> "JPEG"
        }

    fun generateVideoDisplayName(timestampMs: Long): String {
      val formatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
      return "SHT_${formatter.format(Date(timestampMs))}.mp4"
    }
  }
}
