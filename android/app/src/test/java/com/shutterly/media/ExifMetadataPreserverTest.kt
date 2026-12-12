package com.shutterly.media

import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExifMetadataPreserverTest {

  @get:Rule val tempFolder = TemporaryFolder()

  @Test
  fun `enrichAndReadExif populates missing EXIF tags and reads them back`() {
    val file = tempFolder.newFile("capture_missing_exif.jpg")
    file.writeBytes(MINIMAL_JPEG_BYTES)

    val factory = FakeExifDocumentFactory()
    val preserver = ExifMetadataPreserver(timeZone = TimeZone.getTimeZone("UTC"), documentFactory = factory)
    val capturedAtMs = 1_765_539_679_321L // 2025-12-12T11:41:19.321Z
    val result =
        preserver.enrichAndReadExif(
            file = file,
            fallback =
                CapturedPhotoExifMetadata(
                    orientation = ExifInterface.ORIENTATION_ROTATE_90,
                    timestampMs = capturedAtMs,
                    focalLengthMm = 5.4f,
                    apertureFNumber = 1.8f,
                    iso = 200,
                    exposureTimeNs = 10_000_000L, // 0.01s
                    make = "samsung",
                    model = "SM-S931B",
                    lensModel = "Shutterly Camera 0 (5.4mm)",
                ),
            capturedAtMs = capturedAtMs,
            imageWidth = 4080,
            imageHeight = 3060,
        )

    assertEquals(ExifInterface.ORIENTATION_ROTATE_90, result.orientation)
    assertEquals(90, result.rotationDegrees)
    assertEquals("2025:12:12 11:41:19", result.dateTimeOriginal)
    assertEquals(5.4, result.focalLengthMm ?: -1.0, 0.01)
    assertEquals(1.8, result.apertureFNumber ?: -1.0, 0.01)
    assertEquals(200, result.iso)
    assertEquals(0.01, result.exposureTimeSec ?: -1.0, 0.0001)
    assertEquals("samsung", result.make)
    assertEquals("SM-S931B", result.model)
    assertEquals("Shutterly Camera 0 (5.4mm)", result.lensModel)
    assertEquals("Shutterly", result.software)

    val doc = factory.open(file)
    assertTrue(doc.savedCount >= 1)
    assertEquals(
        ExifInterface.ORIENTATION_ROTATE_90,
        doc.getAttributeInt(ExifInterface.TAG_ORIENTATION, -1),
    )
    assertEquals("5400/1000", doc.getAttribute(ExifInterface.TAG_FOCAL_LENGTH))
    assertEquals("180/100", doc.getAttribute(ExifInterface.TAG_F_NUMBER))
    assertEquals("321", doc.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL))
    assertEquals("+00:00", doc.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
    assertEquals(4080, doc.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, -1))
    assertEquals(3060, doc.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, -1))
  }

  @Test
  fun `enrichAndReadExif preserves existing HAL tags without overwriting`() {
    val file = tempFolder.newFile("capture_hal_exif.jpg")
    file.writeBytes(MINIMAL_JPEG_BYTES)

    val factory = FakeExifDocumentFactory()
    factory.open(file).apply {
      setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_270.toString())
      setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:01:01 08:30:00")
      setAttribute(ExifInterface.TAG_FOCAL_LENGTH, "7000/1000")
      setAttribute(ExifInterface.TAG_F_NUMBER, "240/100")
      setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, "800")
      setAttribute(ExifInterface.TAG_EXPOSURE_TIME, "0.004")
      setAttribute(ExifInterface.TAG_MAKE, "Samsung")
      setAttribute(ExifInterface.TAG_MODEL, "Galaxy S25")
      saveAttributes()
    }

    val preserver = ExifMetadataPreserver(timeZone = TimeZone.getTimeZone("UTC"), documentFactory = factory)
    val result =
        preserver.enrichAndReadExif(
            file = file,
            fallback =
                CapturedPhotoExifMetadata(
                    orientation = ExifInterface.ORIENTATION_NORMAL,
                    timestampMs = 1_700_000_000_000L,
                    focalLengthMm = 5.4f,
                    apertureFNumber = 1.8f,
                    iso = 100,
                    exposureTimeNs = 20_000_000L,
                    make = "OtherMake",
                    model = "OtherModel",
                    lensModel = "3x Tele",
                ),
        )

    assertEquals(ExifInterface.ORIENTATION_ROTATE_270, result.orientation)
    assertEquals(270, result.rotationDegrees)
    assertEquals("2026:01:01 08:30:00", result.dateTimeOriginal)
    assertEquals(7.0, result.focalLengthMm ?: -1.0, 0.01)
    assertEquals(2.4, result.apertureFNumber ?: -1.0, 0.01)
    assertEquals(800, result.iso)
    assertEquals(0.004, result.exposureTimeSec ?: -1.0, 0.0001)
    assertEquals("Samsung", result.make)
    assertEquals("Galaxy S25", result.model)
    assertEquals("3x Tele", result.lensModel)
  }

  @Test
  fun `copyExif preserves camera metadata and updates cropped dimensions`() {
    val source = tempFolder.newFile("source.jpg")
    val cropped = tempFolder.newFile("cropped.jpg")
    source.writeBytes(MINIMAL_JPEG_BYTES)
    cropped.writeBytes(MINIMAL_JPEG_BYTES)

    val factory = FakeExifDocumentFactory()
    factory.open(source).apply {
      setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
      setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:12:12 15:41:19")
      setAttribute(ExifInterface.TAG_FOCAL_LENGTH, "5400/1000")
      setAttribute(ExifInterface.TAG_F_NUMBER, "180/100")
      setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, "160")
      setAttribute(ExifInterface.TAG_EXPOSURE_TIME, "0.008")
      setAttribute(ExifInterface.TAG_MAKE, "samsung")
      setAttribute(ExifInterface.TAG_MODEL, "SM-S931B")
      setAttribute(ExifInterface.TAG_LENS_MODEL, "Wide 5.4mm f/1.8")
      setAttribute(ExifInterface.TAG_GPS_LATITUDE, "37/1,46/1,30/1")
      setAttribute(ExifInterface.TAG_IMAGE_WIDTH, "4080")
      setAttribute(ExifInterface.TAG_IMAGE_LENGTH, "3060")
      saveAttributes()
    }

    val preserver = ExifMetadataPreserver(documentFactory = factory)
    preserver.copyExif(sourceFile = source, targetFile = cropped, targetWidth = 3060, targetHeight = 3060)

    val copied = preserver.readExif(cropped)
    assertEquals(ExifInterface.ORIENTATION_ROTATE_90, copied.orientation)
    assertEquals("2026:12:12 15:41:19", copied.dateTimeOriginal)
    assertNotNull(copied.focalLengthMm)
    assertEquals(5.4, copied.focalLengthMm ?: -1.0, 0.01)
    assertEquals(1.8, copied.apertureFNumber ?: -1.0, 0.01)
    assertEquals(160, copied.iso)
    assertEquals(0.008, copied.exposureTimeSec ?: -1.0, 0.0001)
    assertEquals("samsung", copied.make)
    assertEquals("SM-S931B", copied.model)
    assertEquals("Wide 5.4mm f/1.8", copied.lensModel)

    val rawCroppedExif = factory.open(cropped)
    assertEquals("37/1,46/1,30/1", rawCroppedExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
    assertEquals(3060, rawCroppedExif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, -1))
    assertEquals(3060, rawCroppedExif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, -1))
    assertEquals(3060, rawCroppedExif.getAttributeInt(ExifInterface.TAG_PIXEL_X_DIMENSION, -1))
    assertEquals(3060, rawCroppedExif.getAttributeInt(ExifInterface.TAG_PIXEL_Y_DIMENSION, -1))
  }

  @Test
  fun `rotation conversion helpers map degrees and EXIF orientation accurately`() {
    assertEquals(
        ExifInterface.ORIENTATION_NORMAL,
        ExifMetadataPreserver.exifOrientationFromRotationDegrees(0),
    )
    assertEquals(
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifMetadataPreserver.exifOrientationFromRotationDegrees(90),
    )
    assertEquals(
        ExifInterface.ORIENTATION_ROTATE_180,
        ExifMetadataPreserver.exifOrientationFromRotationDegrees(180),
    )
    assertEquals(
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifMetadataPreserver.exifOrientationFromRotationDegrees(-90),
    )
    assertEquals(
        90,
        ExifMetadataPreserver.rotationDegreesFromExifOrientation(ExifInterface.ORIENTATION_ROTATE_90),
    )
    assertEquals(
        270,
        ExifMetadataPreserver.rotationDegreesFromExifOrientation(ExifInterface.ORIENTATION_ROTATE_270),
    )
  }

  @Test
  fun `enrichAndReadExif merges fallback in memory without saveAttributes when allowWrite is false`() {
    val file = tempFolder.newFile("capture_raw.dng")
    file.writeBytes(byteArrayOf(0x49, 0x49, 0x2A, 0x00))

    val factory = FakeExifDocumentFactory()
    factory.open(file).apply {
      setAttribute(ExifInterface.TAG_MAKE, "samsung")
      setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, "400")
    }

    val preserver = ExifMetadataPreserver(timeZone = TimeZone.getTimeZone("UTC"), documentFactory = factory)
    val result =
        preserver.enrichAndReadExif(
            file = file,
            fallback =
                CapturedPhotoExifMetadata(
                    orientation = ExifInterface.ORIENTATION_ROTATE_90,
                    timestampMs = 1_765_539_679_321L,
                    focalLengthMm = 5.4f,
                    apertureFNumber = 1.8f,
                    iso = 100,
                    exposureTimeNs = 10_000_000L,
                    model = "SM-S931B",
                    lensModel = "Shutterly Camera 0 (5.4mm)",
                ),
            allowWrite = false,
        )

    assertEquals(0, factory.open(file).savedCount)
    assertEquals("samsung", result.make)
    assertEquals(400, result.iso)
    assertEquals("SM-S931B", result.model)
    assertEquals(ExifInterface.ORIENTATION_ROTATE_90, result.orientation)
    assertEquals(90, result.rotationDegrees)
    assertEquals(5.4, result.focalLengthMm ?: -1.0, 0.01)
  }

  internal class InMemoryExifDocument : ExifDocument {
    private val attributes = linkedMapOf<String, String>()
    var savedCount = 0

    override fun getAttribute(tag: String): String? = attributes[tag]

    override fun getAttributeInt(tag: String, defaultValue: Int): Int =
        attributes[tag]?.trim()?.toIntOrNull() ?: defaultValue

    override fun getAttributeDouble(tag: String, defaultValue: Double): Double {
      val raw = attributes[tag]?.trim() ?: return defaultValue
      if (raw.contains('/')) {
        val parts = raw.split('/', limit = 2)
        val num = parts.getOrNull(0)?.toDoubleOrNull()
        val den = parts.getOrNull(1)?.toDoubleOrNull()
        if (num != null && den != null && den != 0.0) {
          return num / den
        }
      }
      return raw.toDoubleOrNull() ?: defaultValue
    }

    override fun setAttribute(tag: String, value: String?) {
      if (value == null) {
        attributes.remove(tag)
      } else {
        attributes[tag] = value
      }
    }

    override fun saveAttributes() {
      savedCount += 1
    }
  }

  internal class FakeExifDocumentFactory : ExifDocumentFactory {
    private val docs = linkedMapOf<String, InMemoryExifDocument>()

    override fun open(file: File): InMemoryExifDocument =
        docs.getOrPut(file.absolutePath) { InMemoryExifDocument() }
  }

  companion object {
    val MINIMAL_JPEG_BYTES =
        byteArrayOf(
            0xFF.toByte(),
            0xD8.toByte(),
            0xFF.toByte(),
            0xE0.toByte(),
            0x00,
            0x10,
            0x4A,
            0x46,
            0x49,
            0x46,
            0x00,
            0x01,
            0x01,
            0x01,
            0x00,
            0x48,
            0x00,
            0x48,
            0x00,
            0x00,
            0xFF.toByte(),
            0xD9.toByte(),
        )
  }
}
