package com.shutterly.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.view.Surface
import androidx.exifinterface.media.ExifInterface
import java.io.File

/** Result produced after encoding a still image into a `.heic` container. */
data class HeifEncodeResult(
    val file: File,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
)

/** Abstraction for encoding a captured still image into HEIC/HEIF (`image/heic`). */
interface HeifStillEncoder {
  fun encodeJpegToHeif(
      sourceJpegFile: File,
      targetHeifFile: File,
      quality: Int = DEFAULT_HEIF_QUALITY,
  ): HeifEncodeResult

  companion object {
    const val DEFAULT_HEIF_QUALITY = 92
  }
}

/**
 * Hardware/platform HEIC still encoder backed by Android `MediaCodec` (`image/vnd.android.heic`)
 * and `MediaMuxer.OutputFormat.MUXER_OUTPUT_HEIF` (API 28+).
 */
internal class AndroidHeifStillEncoder : HeifStillEncoder {

  override fun encodeJpegToHeif(
      sourceJpegFile: File,
      targetHeifFile: File,
      quality: Int,
  ): HeifEncodeResult {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
      throw CameraSessionException("HEIF still capture requires Android 9 (API 28) or higher.")
    }
    if (!sourceJpegFile.exists() || !sourceJpegFile.isFile || sourceJpegFile.length() <= 0L) {
      throw CameraSessionException("HEIF source file is missing or empty: ${sourceJpegFile.path}")
    }

    val orientation =
        runCatching {
              ExifInterface(sourceJpegFile.absolutePath)
                  .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
            .getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val rawBitmap =
        BitmapFactory.decodeFile(sourceJpegFile.absolutePath)
            ?: throw CameraSessionException("Unable to decode captured still image for HEIF encoding.")
    val uprightBitmap = applyExifOrientation(rawBitmap, orientation)
    if (uprightBitmap !== rawBitmap) {
      rawBitmap.recycle()
    }

    val width = uprightBitmap.width
    val height = uprightBitmap.height
    if (width <= 0 || height <= 0) {
      uprightBitmap.recycle()
      throw CameraSessionException("Invalid image dimensions for HEIF encoding: ${width}x${height}")
    }

    targetHeifFile.parentFile?.mkdirs()

    var codec: MediaCodec? = null
    var inputSurface: Surface? = null
    var muxer: MediaMuxer? = null
    var muxerStarted = false

    try {
      val format =
          MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
            )
            setInteger(
                MediaFormat.KEY_BITRATE_MODE,
                MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ,
            )
            setInteger(MediaFormat.KEY_QUALITY, quality.coerceIn(50, 100))
            setInteger(MediaFormat.KEY_FRAME_RATE, 1)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0)
          }

      codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC)
      codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      inputSurface = codec.createInputSurface()
      muxer = MediaMuxer(targetHeifFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_HEIF)
      codec.start()

      val canvas = inputSurface.lockCanvas(null)
      try {
        canvas.drawBitmap(uprightBitmap, 0f, 0f, null)
      } finally {
        inputSurface.unlockCanvasAndPost(canvas)
      }
      codec.signalEndOfInputStream()

      var trackIndex = -1
      val bufferInfo = MediaCodec.BufferInfo()
      var sawEos = false
      while (!sawEos) {
        val outputIndex = codec.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
        when {
          outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
            // Wait for encoder buffer
          }
          outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
            if (muxerStarted) {
              throw CameraSessionException("HEIF encoder reported duplicate output format change.")
            }
            trackIndex = muxer.addTrack(codec.outputFormat)
            muxer.start()
            muxerStarted = true
          }
          outputIndex >= 0 -> {
            val encodedBuffer = codec.getOutputBuffer(outputIndex)
            if (encodedBuffer != null &&
                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                bufferInfo.size > 0) {
              if (!muxerStarted) {
                trackIndex = muxer.addTrack(codec.outputFormat)
                muxer.start()
                muxerStarted = true
              }
              encodedBuffer.position(bufferInfo.offset)
              encodedBuffer.limit(bufferInfo.offset + bufferInfo.size)
              muxer.writeSampleData(trackIndex, encodedBuffer, bufferInfo)
            }
            codec.releaseOutputBuffer(outputIndex, false)
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              sawEos = true
            }
          }
        }
      }

      if (!targetHeifFile.exists() || targetHeifFile.length() <= 0L) {
        throw CameraSessionException("HEIF encoder produced an empty output file.")
      }

      return HeifEncodeResult(
          file = targetHeifFile,
          width = width,
          height = height,
          fileSizeBytes = targetHeifFile.length(),
      )
    } catch (t: Throwable) {
      targetHeifFile.delete()
      if (t is CameraSessionException) throw t
      throw CameraSessionException("Failed to encode HEIF still image: ${t.message}", t)
    } finally {
      uprightBitmap.recycle()
      if (muxerStarted) {
        runCatching { muxer?.stop() }
      }
      runCatching { muxer?.release() }
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { inputSurface?.release() }
    }
  }

  private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.postRotate(90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.postRotate(270f)
        matrix.postScale(-1f, 1f)
      }
      else -> return bitmap
    }
    return if (matrix.isIdentity) {
      bitmap
    } else {
      Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
  }

  companion object {
    private const val DEQUEUE_TIMEOUT_US = 25_000L
  }
}
