package com.shutterly.media

import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Abstraction over [androidx.exifinterface.media.ExifInterface] so EXIF preservation and
 * enrichment logic can be unit-tested deterministically on the JVM without Android SDK `Pair` stubs.
 */
interface ExifDocument {
  fun getAttribute(tag: String): String?

  fun getAttributeInt(tag: String, defaultValue: Int): Int

  fun getAttributeDouble(tag: String, defaultValue: Double): Double

  fun setAttribute(tag: String, value: String?)

  fun saveAttributes()
}

fun interface ExifDocumentFactory {
  fun open(file: File): ExifDocument
}

internal object AndroidExifDocumentFactory : ExifDocumentFactory {
  override fun open(file: File): ExifDocument {
    val delegate = ExifInterface(file.absolutePath)
    return object : ExifDocument {
      override fun getAttribute(tag: String): String? = delegate.getAttribute(tag)

      override fun getAttributeInt(tag: String, defaultValue: Int): Int =
          delegate.getAttributeInt(tag, defaultValue)

      override fun getAttributeDouble(tag: String, defaultValue: Double): Double =
          delegate.getAttributeDouble(tag, defaultValue)

      override fun setAttribute(tag: String, value: String?) {
        delegate.setAttribute(tag, value)
      }

      override fun saveAttributes() {
        delegate.saveAttributes()
      }
    }
  }
}

/**
 * Preserves existing camera HAL EXIF tags across file rewrites/crops and fills any missing
 * standard tags (orientation, timestamp, focal length, aperture, ISO, exposure time, device tags).
 */
class ExifMetadataPreserver(
    private val timeZone: TimeZone = TimeZone.getDefault(),
    private val documentFactory: ExifDocumentFactory = AndroidExifDocumentFactory,
) {

  /**
   * Copies standard EXIF attributes from [sourceFile] onto [targetFile] and updates pixel
   * dimensions when supplied. Existing HAL tags in [sourceFile] are preserved verbatim.
   */
  fun copyExif(
      sourceFile: File,
      targetFile: File,
      targetWidth: Int? = null,
      targetHeight: Int? = null,
  ) {
    val sourceExif = documentFactory.open(sourceFile)
    val targetExif = documentFactory.open(targetFile)

    PRESERVED_TAGS.forEach { tag ->
      val value = sourceExif.getAttribute(tag)
      if (value != null) {
        targetExif.setAttribute(tag, value)
      }
    }

    applyDimensions(targetExif, targetWidth, targetHeight)
    targetExif.saveAttributes()
  }

  /**
   * Enriches missing EXIF tags on [file] from [fallback] and [capturedAtMs] without overwriting
   * tags already written by the camera HAL, then returns the resulting [PreservedExifMetadata].
   */
  fun enrichAndReadExif(
      file: File,
      fallback: CapturedPhotoExifMetadata? = null,
      capturedAtMs: Long = System.currentTimeMillis(),
      imageWidth: Int? = null,
      imageHeight: Int? = null,
      allowWrite: Boolean = true,
  ): PreservedExifMetadata {
    if (!allowWrite) {
      return readAndMergeFallbackInMemory(
          file = file,
          fallback = fallback,
          capturedAtMs = capturedAtMs,
      )
    }
    val exif = documentFactory.open(file)
    var dirty = false

    val currentOrientation =
        exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)
    val fallbackOrientation = fallback?.orientation
    if (currentOrientation == ExifInterface.ORIENTATION_UNDEFINED) {
      val resolvedOrientation =
          if (fallbackOrientation != null && fallbackOrientation > 0) {
            fallbackOrientation
          } else {
            ExifInterface.ORIENTATION_NORMAL
          }
      exif.setAttribute(ExifInterface.TAG_ORIENTATION, resolvedOrientation.toString())
      dirty = true
    }

    val effectiveTimestampMs = fallback?.timestampMs ?: capturedAtMs
    val formattedDateTime = formatExifDateTime(effectiveTimestampMs)
    val subSec = formatSubSec(effectiveTimestampMs)
    val offsetTime = formatOffsetTime(effectiveTimestampMs)

    dirty = setIfMissing(exif, ExifInterface.TAG_DATETIME_ORIGINAL, formattedDateTime) || dirty
    dirty = setIfMissing(exif, ExifInterface.TAG_DATETIME_DIGITIZED, formattedDateTime) || dirty
    dirty = setIfMissing(exif, ExifInterface.TAG_DATETIME, formattedDateTime) || dirty
    dirty = setIfMissing(exif, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, subSec) || dirty
    dirty = setIfMissing(exif, ExifInterface.TAG_SUBSEC_TIME_DIGITIZED, subSec) || dirty
    dirty = setIfMissing(exif, ExifInterface.TAG_SUBSEC_TIME, subSec) || dirty
    dirty = setIfMissing(exif, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, offsetTime) || dirty
    dirty = setIfMissing(exif, ExifInterface.TAG_OFFSET_TIME_DIGITIZED, offsetTime) || dirty
    dirty = setIfMissing(exif, ExifInterface.TAG_OFFSET_TIME, offsetTime) || dirty

    fallback?.focalLengthMm?.takeIf { it.isFinite() && it > 0f }?.let { focalMm ->
      val rational = formatRational(focalMm.toDouble(), scale = 1000)
      dirty = setIfMissing(exif, ExifInterface.TAG_FOCAL_LENGTH, rational) || dirty
    }

    fallback?.apertureFNumber?.takeIf { it.isFinite() && it > 0f }?.let { aperture ->
      val rational = formatRational(aperture.toDouble(), scale = 100)
      dirty = setIfMissing(exif, ExifInterface.TAG_F_NUMBER, rational) || dirty
    }

    fallback?.iso?.takeIf { it > 0 }?.let { iso ->
      dirty = setIfMissing(exif, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, iso.toString()) || dirty
    }

    fallback?.exposureTimeNs?.takeIf { it > 0L }?.let { exposureNs ->
      val seconds = exposureNs.toDouble() / 1_000_000_000.0
      val formattedSeconds = String.format(Locale.US, "%.9f", seconds).trimEnd('0').trimEnd('.')
      dirty = setIfMissing(exif, ExifInterface.TAG_EXPOSURE_TIME, formattedSeconds) || dirty
    }

    fallback?.make?.trim()?.takeIf(String::isNotEmpty)?.let { make ->
      dirty = setIfMissing(exif, ExifInterface.TAG_MAKE, make) || dirty
    }
    fallback?.model?.trim()?.takeIf(String::isNotEmpty)?.let { model ->
      dirty = setIfMissing(exif, ExifInterface.TAG_MODEL, model) || dirty
    }
    fallback?.lensModel?.trim()?.takeIf(String::isNotEmpty)?.let { lensModel ->
      dirty = setIfMissing(exif, ExifInterface.TAG_LENS_MODEL, lensModel) || dirty
    }
    val software = fallback?.software?.trim()?.takeIf(String::isNotEmpty) ?: DEFAULT_SOFTWARE
    dirty = setIfMissing(exif, ExifInterface.TAG_SOFTWARE, software) || dirty

    if (imageWidth != null &&
        imageWidth > 0 &&
        exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0) <= 0) {
      exif.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, imageWidth.toString())
      exif.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, imageWidth.toString())
      dirty = true
    }
    if (imageHeight != null &&
        imageHeight > 0 &&
        exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0) <= 0) {
      exif.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, imageHeight.toString())
      exif.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, imageHeight.toString())
      dirty = true
    }

    if (dirty) {
      exif.saveAttributes()
    }

    return readExifSummary(exif)
  }

  /** Reads normalized EXIF metadata from [file]. */
  fun readExif(file: File): PreservedExifMetadata = readExifSummary(documentFactory.open(file))

  private fun readAndMergeFallbackInMemory(
      file: File,
      fallback: CapturedPhotoExifMetadata?,
      capturedAtMs: Long,
  ): PreservedExifMetadata {
    val doc = runCatching { documentFactory.open(file) }.getOrNull()
    val existing = doc?.let { runCatching { readExifSummary(it) }.getOrNull() }
    val rawOrientation =
        doc?.let {
          runCatching {
            it.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)
          }.getOrDefault(ExifInterface.ORIENTATION_UNDEFINED)
        } ?: ExifInterface.ORIENTATION_UNDEFINED
    val orientation =
        when {
          rawOrientation > 0 && rawOrientation != ExifInterface.ORIENTATION_UNDEFINED ->
              rawOrientation
          fallback?.orientation != null && fallback.orientation > 0 -> fallback.orientation
          else -> ExifInterface.ORIENTATION_NORMAL
        }
    val effectiveTimestampMs = fallback?.timestampMs ?: capturedAtMs
    val exposureSecFallback =
        fallback?.exposureTimeNs?.takeIf { it > 0L }?.let { it.toDouble() / 1_000_000_000.0 }
    return PreservedExifMetadata(
        orientation = orientation,
        rotationDegrees = rotationDegreesFromExifOrientation(orientation),
        dateTimeOriginal = existing?.dateTimeOriginal ?: formatExifDateTime(effectiveTimestampMs),
        focalLengthMm =
            existing?.focalLengthMm
                ?: fallback?.focalLengthMm?.takeIf { it.isFinite() && it > 0f }?.toDouble(),
        apertureFNumber =
            existing?.apertureFNumber
                ?: fallback?.apertureFNumber?.takeIf { it.isFinite() && it > 0f }?.toDouble(),
        iso = existing?.iso ?: fallback?.iso?.takeIf { it > 0 },
        exposureTimeSec = existing?.exposureTimeSec ?: exposureSecFallback,
        make = existing?.make ?: fallback?.make?.trim()?.takeIf(String::isNotEmpty),
        model = existing?.model ?: fallback?.model?.trim()?.takeIf(String::isNotEmpty),
        lensModel =
            existing?.lensModel ?: fallback?.lensModel?.trim()?.takeIf(String::isNotEmpty),
        software =
            existing?.software
                ?: fallback?.software?.trim()?.takeIf(String::isNotEmpty)
                ?: DEFAULT_SOFTWARE,
    )
  }

  private fun readExifSummary(exif: ExifDocument): PreservedExifMetadata {
    val orientation =
        exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    val focalLength = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
    val aperture = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0)
    val iso =
        exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, -1).let { value ->
          if (value > 0) value else exif.getAttributeInt(ExifInterface.TAG_ISO_SPEED, -1)
        }
    val exposureSec = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0)

    return PreservedExifMetadata(
        orientation = orientation,
        rotationDegrees = rotationDegreesFromExifOrientation(orientation),
        dateTimeOriginal =
            exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
        focalLengthMm = focalLength.takeIf { it > 0.0 },
        apertureFNumber = aperture.takeIf { it > 0.0 },
        iso = iso.takeIf { it > 0 },
        exposureTimeSec = exposureSec.takeIf { it > 0.0 },
        make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim()?.takeIf(String::isNotEmpty),
        model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()?.takeIf(String::isNotEmpty),
        lensModel =
            exif.getAttribute(ExifInterface.TAG_LENS_MODEL)?.trim()?.takeIf(String::isNotEmpty),
        software = exif.getAttribute(ExifInterface.TAG_SOFTWARE)?.trim()?.takeIf(String::isNotEmpty),
    )
  }

  private fun applyDimensions(exif: ExifDocument, width: Int?, height: Int?) {
    if (width != null && width > 0) {
      exif.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, width.toString())
      exif.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, width.toString())
    }
    if (height != null && height > 0) {
      exif.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, height.toString())
      exif.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, height.toString())
    }
  }

  private fun setIfMissing(exif: ExifDocument, tag: String, value: String): Boolean {
    val existing = exif.getAttribute(tag)?.trim()
    if (!existing.isNullOrEmpty()) {
      return false
    }
    exif.setAttribute(tag, value)
    return true
  }

  private fun formatExifDateTime(timestampMs: Long): String {
    val formatter = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
    formatter.timeZone = timeZone
    return formatter.format(Date(timestampMs))
  }

  private fun formatSubSec(timestampMs: Long): String {
    val millis = ((timestampMs % 1000L) + 1000L) % 1000L
    return String.format(Locale.US, "%03d", millis)
  }

  private fun formatOffsetTime(timestampMs: Long): String {
    val offsetMinutes = timeZone.getOffset(timestampMs) / 60_000
    val sign = if (offsetMinutes >= 0) "+" else "-"
    val absMinutes = abs(offsetMinutes)
    return String.format(Locale.US, "%s%02d:%02d", sign, absMinutes / 60, absMinutes % 60)
  }

  private fun formatRational(value: Double, scale: Int): String {
    val numerator = (value * scale).roundToInt().coerceAtLeast(1)
    return "$numerator/$scale"
  }

  companion object {
    const val DEFAULT_SOFTWARE = "Shutterly"

    fun rotationDegreesFromExifOrientation(orientation: Int): Int =
        when (orientation) {
          ExifInterface.ORIENTATION_ROTATE_90,
          ExifInterface.ORIENTATION_TRANSPOSE -> 90
          ExifInterface.ORIENTATION_ROTATE_180,
          ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
          ExifInterface.ORIENTATION_ROTATE_270,
          ExifInterface.ORIENTATION_TRANSVERSE -> 270
          else -> 0
        }

    fun exifOrientationFromRotationDegrees(degrees: Int): Int {
      val normalized = ((degrees % 360) + 360) % 360
      return when {
        normalized in 45 until 135 -> ExifInterface.ORIENTATION_ROTATE_90
        normalized in 135 until 225 -> ExifInterface.ORIENTATION_ROTATE_180
        normalized in 225 until 315 -> ExifInterface.ORIENTATION_ROTATE_270
        else -> ExifInterface.ORIENTATION_NORMAL
      }
    }

    private val PRESERVED_TAGS =
        listOf(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_SUBSEC_TIME,
            ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
            ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_APERTURE_VALUE,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_ISO_SPEED,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_SHUTTER_SPEED_VALUE,
            ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
            ExifInterface.TAG_EXPOSURE_MODE,
            ExifInterface.TAG_EXPOSURE_PROGRAM,
            ExifInterface.TAG_METERING_MODE,
            ExifInterface.TAG_LIGHT_SOURCE,
            ExifInterface.TAG_FLASH,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
            ExifInterface.TAG_SCENE_CAPTURE_TYPE,
            ExifInterface.TAG_COLOR_SPACE,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_LENS_MAKE,
            ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_LENS_SPECIFICATION,
            ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_BODY_SERIAL_NUMBER,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_PROCESSING_METHOD,
        )
  }
}
