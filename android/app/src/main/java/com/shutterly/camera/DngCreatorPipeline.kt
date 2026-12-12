package com.shutterly.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.media.Image
import androidx.exifinterface.media.ExifInterface
import com.shutterly.media.ExifMetadataPreserver
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** Input payload for writing a Camera2 `RAW_SENSOR` image into a valid Adobe DNG file. */
data class DngWriteRequest(
    val characteristics: CameraCharacteristics,
    val captureResult: CaptureResult,
    val image: Image,
    val outputFile: File,
    val rotationDegrees: Int,
    val description: String? = null,
)

/** Result produced after writing a DNG file via [DngCreator]. */
data class DngWriteResult(
    val file: File,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val exifOrientation: Int,
)

/** Abstraction over [DngCreator] so DNG metadata/orientation wiring can be tested on JVM. */
interface DngFileWriter {
  fun writeDng(request: DngWriteRequest): DngWriteResult
}

/** Platform [DngCreator] implementation embedding characteristics, capture result, orientation & lens info. */
object AndroidDngFileWriter : DngFileWriter {
  override fun writeDng(request: DngWriteRequest): DngWriteResult {
    val exifOrientation = resolveDngExifOrientation(request.rotationDegrees)
    request.outputFile.parentFile?.mkdirs()
    DngCreator(request.characteristics, request.captureResult).use { creator ->
      creator.setOrientation(exifOrientation)
      request.description?.trim()?.takeIf(String::isNotEmpty)?.let { desc ->
        creator.setDescription(desc)
      }
      FileOutputStream(request.outputFile).use { output ->
        creator.writeImage(output, request.image)
      }
    }
    return DngWriteResult(
        file = request.outputFile,
        width = request.image.width,
        height = request.image.height,
        fileSizeBytes = request.outputFile.length(),
        exifOrientation = exifOrientation,
    )
  }

  fun resolveDngExifOrientation(rotationDegrees: Int): Int {
    val mapped = ExifMetadataPreserver.exifOrientationFromRotationDegrees(rotationDegrees)
    return if (mapped == ExifInterface.ORIENTATION_UNDEFINED) {
      ExifInterface.ORIENTATION_NORMAL
    } else {
      mapped
    }
  }
}

/** Recorded Camera2 capture result entry keyed by hardware `SENSOR_TIMESTAMP` nanoseconds. */
data class CaptureResultRecord<T>(
    val sensorTimestampNs: Long,
    val result: T,
    val activePhysicalCameraId: String? = null,
)

/**
 * Bounded thread-safe ring buffer matching `ImageProxy.imageInfo.timestamp` against hardware
 * `CaptureResult.SENSOR_TIMESTAMP` so [DngCreator] receives the exact frame's [TotalCaptureResult].
 */
class CaptureResultRingBuffer<T>(
    private val maxEntries: Int = DEFAULT_CAPACITY,
) {
  private val entries = ArrayDeque<CaptureResultRecord<T>>(maxEntries)

  @Synchronized
  fun record(
      sensorTimestampNs: Long,
      result: T,
      activePhysicalCameraId: String? = null,
  ) {
    if (entries.size >= maxEntries) {
      entries.removeFirst()
    }
    entries.addLast(
        CaptureResultRecord(
            sensorTimestampNs = sensorTimestampNs,
            result = result,
            activePhysicalCameraId = activePhysicalCameraId,
        ),
    )
  }

  @Synchronized
  fun findMatch(imageTimestampNs: Long): CaptureResultRecord<T>? {
    if (entries.isEmpty()) return null
    entries.lastOrNull { it.sensorTimestampNs == imageTimestampNs }?.let { return it }
    if (imageTimestampNs > 0L) {
      val closest =
          entries.minByOrNull { abs(it.sensorTimestampNs - imageTimestampNs) }
      if (closest != null && abs(closest.sensorTimestampNs - imageTimestampNs) <= MAX_DRIFT_NS) {
        return closest
      }
    }
    return entries.lastOrNull()
  }

  @Synchronized
  fun latest(): CaptureResultRecord<T>? = entries.lastOrNull()

  @Synchronized
  fun clear() {
    entries.clear()
  }

  companion object {
    private const val DEFAULT_CAPACITY = 16
    private const val MAX_DRIFT_NS = 50_000_000L // 50 ms
  }
}

/** Formats human-readable lens/timestamp/software metadata for `DngCreator.setDescription`. */
object DngMetadataFormatter {
  fun buildDescription(
      cameraId: String,
      physicalCameraId: String?,
      focalLengthMm: Float?,
      apertureFNumber: Float?,
      capturedAtMs: Long,
      timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).apply {
      this.timeZone = timeZone
    }
    val lensTag =
        if (!physicalCameraId.isNullOrBlank() && physicalCameraId != cameraId) {
          "$cameraId/$physicalCameraId"
        } else {
          cameraId
        }
    val focalPart = focalLengthMm?.let { String.format(Locale.US, "%.1fmm", it) }
    val aperturePart = apertureFNumber?.let { String.format(Locale.US, "f/%.1f", it) }
    val optics = listOfNotNull(focalPart, aperturePart).joinToString(" ").ifEmpty { "lens" }
    return "Shutterly Camera $lensTag ($optics) @ ${formatter.format(Date(capturedAtMs))}"
  }
}

typealias TotalCaptureResultCache = CaptureResultRingBuffer<TotalCaptureResult>
