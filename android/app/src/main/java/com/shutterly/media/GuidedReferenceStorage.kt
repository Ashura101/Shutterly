package com.shutterly.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Copies and deletes app-managed reference photo files (never the user's originals). */
interface GuidedReferenceStorage {
  suspend fun importReference(
      sourceFile: File,
      referenceId: String,
      title: String,
  ): StoredReferenceImage

  suspend fun deleteReference(referenceId: String)
}

/** Reads pixel dimensions without decoding full-resolution bitmaps. */
interface ReferenceImageDecoder {
  fun decodeDimensions(file: File): ReferenceImageDimensions?
}

data class ReferenceImageDimensions(val widthPx: Int, val heightPx: Int)

/** Writes a bounded JPEG thumbnail for a reference photo. */
interface ReferenceThumbnailWriter {
  fun writeThumbnail(
      sourceFile: File,
      targetFile: File,
      maxDimensionPx: Int,
      jpegQuality: Int,
  ): ReferenceImageDimensions?
}

class AndroidReferenceImageDecoder : ReferenceImageDecoder {
  override fun decodeDimensions(file: File): ReferenceImageDimensions? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    // Stored dimensions swap for 90°/270°/transpose/transverse orientations so the persisted
    // aspect ratio matches the upright reference shown in the overlay.
    return ReferenceImageExif.orientedDimensions(
        widthPx = options.outWidth,
        heightPx = options.outHeight,
        orientation = ReferenceImageExif.readOrientation(file),
    )
  }
}

object AndroidReferenceThumbnailWriter : ReferenceThumbnailWriter {
  private const val TAG = "ReferenceThumbnail"

  override fun writeThumbnail(
      sourceFile: File,
      targetFile: File,
      maxDimensionPx: Int,
      jpegQuality: Int,
  ): ReferenceImageDimensions? {
    if (maxDimensionPx <= 0) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
    val decoded =
        runCatching {
              BitmapFactory.decodeFile(
                  sourceFile.absolutePath,
                  BitmapFactory.Options().apply { inSampleSize = sampleSize },
              )
            }
            .getOrNull() ?: return null

    val transformed = applyExifTransform(decoded, ReferenceImageExif.readOrientation(sourceFile))
    val scale =
        (maxDimensionPx.toFloat() / max(transformed.width, transformed.height))
            .coerceAtMost(1f)
            .takeIf { it < 1f }
    val finalBitmap =
        if (scale != null) {
          Bitmap.createScaledBitmap(
              transformed,
              (transformed.width * scale).toInt().coerceAtLeast(1),
              (transformed.height * scale).toInt().coerceAtLeast(1),
              true,
          )
        } else {
          transformed
        }

    return try {
      targetFile.parentFile?.mkdirs()
      FileOutputStream(targetFile).use { stream ->
        finalBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, stream)
      }
      ReferenceImageDimensions(finalBitmap.width, finalBitmap.height)
    } catch (exception: IOException) {
      Log.w(TAG, "Unable to write reference thumbnail", exception)
      null
    } finally {
      if (finalBitmap !== transformed) finalBitmap.recycle()
      if (transformed !== decoded) transformed.recycle()
      decoded.recycle()
    }
  }

  private fun computeInSampleSize(widthPx: Int, heightPx: Int, maxDimensionPx: Int): Int {
    var sampleSize = 1
    var longest = max(widthPx, heightPx)
    while (longest / 2 >= maxDimensionPx) {
      longest /= 2
      sampleSize *= 2
    }
    return sampleSize
  }

  private fun applyExifTransform(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = createExifMatrix(orientation) ?: return bitmap
    return runCatching {
          Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
        .getOrDefault(bitmap)
  }

  private fun createExifMatrix(orientation: Int): Matrix? =
      when (orientation) {
        ExifInterface.ORIENTATION_NORMAL -> null
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Matrix().apply { setScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { setRotate(180f) }
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> Matrix().apply { setScale(1f, -1f) }
        ExifInterface.ORIENTATION_TRANSPOSE ->
            Matrix().apply {
              setRotate(90f)
              postScale(-1f, 1f)
            }
        ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { setRotate(90f) }
        ExifInterface.ORIENTATION_TRANSVERSE ->
            Matrix().apply {
              setRotate(-90f)
              postScale(-1f, 1f)
            }
        ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { setRotate(-90f) }
        else -> null
      }
}

/**
 * File-backed reference storage under [rootDir] (`filesDir/guided` in production):
 * `references/<id>/<safe-name>` for the immutable copy and `references/<id>/thumb.jpg` for the
 * overlay thumbnail. Originals selected by the user are only read, never modified or moved.
 */
class FileGuidedReferenceStorage(
    private val rootDir: File,
    private val imageDecoder: ReferenceImageDecoder = AndroidReferenceImageDecoder(),
    private val thumbnailWriter: ReferenceThumbnailWriter = AndroidReferenceThumbnailWriter,
    private val maxThumbnailDimensionPx: Int = DEFAULT_THUMBNAIL_MAX_DIMENSION_PX,
    private val thumbnailJpegQuality: Int = DEFAULT_THUMBNAIL_JPEG_QUALITY,
) : GuidedReferenceStorage {

  override suspend fun importReference(
      sourceFile: File,
      referenceId: String,
      title: String,
  ): StoredReferenceImage =
      withContext(Dispatchers.IO) {
        require(sourceFile.isFile) { "Reference source file does not exist: $sourceFile" }
        require(isValidReferenceId(referenceId)) {
          "Invalid reference id '$referenceId': expected a single path segment."
        }

        val referenceDir = File(referencesDir(), referenceId)
        if (!referenceDir.exists() && !referenceDir.mkdirs()) {
          throw MediaStorageException("Unable to create reference directory: $referenceDir")
        }

        try {
          val imageFile = File(referenceDir, safeFileName(title, sourceFile.extension))
          sourceFile.copyTo(imageFile, overwrite = true)

          val dimensions =
              imageDecoder.decodeDimensions(imageFile)
                  ?: throw MediaStorageException("Unsupported or unreadable reference image.")
          val aspectRatio =
              if (dimensions.heightPx > 0) {
                dimensions.widthPx.toFloat() / dimensions.heightPx.toFloat()
              } else {
                1f
              }

          val thumbnailFile = File(referenceDir, THUMBNAIL_FILE_NAME)
          val thumbnailDimensions =
              runCatching {
                    thumbnailWriter.writeThumbnail(
                        sourceFile = imageFile,
                        targetFile = thumbnailFile,
                        maxDimensionPx = maxThumbnailDimensionPx,
                        jpegQuality = thumbnailJpegQuality,
                    )
                  }
                  .getOrNull()

          StoredReferenceImage(
              imageUri = imageFile.toURI().toString(),
              thumbnailUri =
                  thumbnailFile.takeIf { thumbnailDimensions != null && it.exists() }?.toURI()
                      ?.toString(),
              widthPx = dimensions.widthPx,
              heightPx = dimensions.heightPx,
              aspectRatio = aspectRatio,
          )
        } catch (throwable: Throwable) {
          referenceDir.deleteRecursively()
          throw throwable
        }
      }

  override suspend fun deleteReference(referenceId: String) {
    if (!isValidReferenceId(referenceId)) return
    withContext(Dispatchers.IO) { File(referencesDir(), referenceId).deleteRecursively() }
  }

  private fun referencesDir(): File = File(rootDir, REFERENCES_DIR_NAME)

  /** Rejects separators, traversal segments, and anything that is not one safe path segment. */
  private fun isValidReferenceId(referenceId: String): Boolean =
      referenceId.isNotBlank() &&
          referenceId != "." &&
          referenceId != ".." &&
          referenceId.none { it == '/' || it == '\\' || it == '\u0000' }

  private fun safeFileName(title: String, extension: String): String {
    val base =
        title.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").take(MAX_FILE_NAME_LENGTH).ifBlank {
          "reference"
        }
    val suffix = extension.trim().lowercase().takeIf { it.isNotEmpty() } ?: "jpg"
    return "$base.$suffix"
  }

  companion object {
    const val DEFAULT_THUMBNAIL_MAX_DIMENSION_PX = 512
    const val DEFAULT_THUMBNAIL_JPEG_QUALITY = 85
    private const val MAX_FILE_NAME_LENGTH = 48
    private const val REFERENCES_DIR_NAME = "references"
    private const val THUMBNAIL_FILE_NAME = "thumb.jpg"
  }
}
