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
    return ReferenceImageDimensions(options.outWidth, options.outHeight)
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

    val rotated = applyExifRotation(decoded, readExifRotationDegrees(sourceFile))
    val scale =
        (maxDimensionPx.toFloat() / max(rotated.width, rotated.height))
            .coerceAtMost(1f)
            .takeIf { it < 1f }
    val finalBitmap =
        if (scale != null) {
          Bitmap.createScaledBitmap(
              rotated,
              (rotated.width * scale).toInt().coerceAtLeast(1),
              (rotated.height * scale).toInt().coerceAtLeast(1),
              true,
          )
        } else {
          rotated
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
      if (finalBitmap !== rotated) finalBitmap.recycle()
      if (rotated !== decoded) rotated.recycle()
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

  private fun readExifRotationDegrees(file: File): Int =
      runCatching {
            when (ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )) {
              ExifInterface.ORIENTATION_ROTATE_90 -> 90
              ExifInterface.ORIENTATION_ROTATE_180 -> 180
              ExifInterface.ORIENTATION_ROTATE_270 -> 270
              else -> 0
            }
          }
          .getOrDefault(0)

  private fun applyExifRotation(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
    if (rotationDegrees == 0) return bitmap
    val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
    return runCatching {
          Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
        .getOrDefault(bitmap)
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
        require(referenceId.isNotBlank()) { "Reference id must not be blank." }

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
    if (referenceId.isBlank()) return
    withContext(Dispatchers.IO) { File(referencesDir(), referenceId).deleteRecursively() }
  }

  private fun referencesDir(): File = File(rootDir, REFERENCES_DIR_NAME)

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
