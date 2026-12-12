package com.shutterly.camera

import androidx.exifinterface.media.ExifInterface
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DngCreatorPipelineTest {

  @Test
  fun `resolveDngExifOrientation maps rotation degrees to EXIF orientation`() {
    assertEquals(
        ExifInterface.ORIENTATION_NORMAL,
        AndroidDngFileWriter.resolveDngExifOrientation(0),
    )
    assertEquals(
        ExifInterface.ORIENTATION_ROTATE_90,
        AndroidDngFileWriter.resolveDngExifOrientation(90),
    )
    assertEquals(
        ExifInterface.ORIENTATION_ROTATE_180,
        AndroidDngFileWriter.resolveDngExifOrientation(180),
    )
    assertEquals(
        ExifInterface.ORIENTATION_ROTATE_270,
        AndroidDngFileWriter.resolveDngExifOrientation(270),
    )
    assertEquals(
        ExifInterface.ORIENTATION_ROTATE_270,
        AndroidDngFileWriter.resolveDngExifOrientation(-90),
    )
  }

  @Test
  fun `DngMetadataFormatter builds lens and timestamp description`() {
    val description =
        DngMetadataFormatter.buildDescription(
            cameraId = "0",
            physicalCameraId = "6",
            focalLengthMm = 7.0f,
            apertureFNumber = 2.4f,
            capturedAtMs = 1_765_539_679_321L,
            timeZone = TimeZone.getTimeZone("UTC"),
        )

    assertTrue(description.contains("Shutterly Camera 0/6"))
    assertTrue(description.contains("7.0mm"))
    assertTrue(description.contains("f/2.4"))
    assertTrue(description.contains("2025-12-12T11:41:19.321+0000"))
  }

  @Test
  fun `CaptureResultRingBuffer matches exact timestamp, handles bounded drift, and evicts oldest`() {
    val buffer = CaptureResultRingBuffer<String>(maxEntries = 3)
    assertNull(buffer.findMatch(100L))

    buffer.record(1_000_000_000L, "res-1", activePhysicalCameraId = "5")
    buffer.record(2_000_000_000L, "res-2", activePhysicalCameraId = "5")
    buffer.record(3_000_000_000L, "res-3", activePhysicalCameraId = "6")
    buffer.record(4_000_000_000L, "res-4", activePhysicalCameraId = "6")

    // Exact match
    val exact = buffer.findMatch(3_000_000_000L)
    assertNotNull(exact)
    assertEquals("res-3", exact?.result)
    assertEquals("6", exact?.activePhysicalCameraId)

    // Within 50ms drift tolerance
    val near = buffer.findMatch(2_005_000_000L)
    assertEquals("res-2", near?.result)

    // Evicted entry falls back to latest when outside drift
    val fallback = buffer.findMatch(1_000_000_000L)
    assertEquals("res-4", fallback?.result)

    buffer.clear()
    assertNull(buffer.latest())
  }
}
