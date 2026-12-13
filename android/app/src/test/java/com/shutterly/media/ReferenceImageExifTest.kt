package com.shutterly.media

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReferenceImageExifTest {

  @get:Rule val tempFolder = TemporaryFolder()

  @Test
  fun `rotation degrees map every EXIF orientation`() {
    // 1 NORMAL, 2 FLIP_HORIZONTAL, 3 ROTATE_180, 4 FLIP_VERTICAL, 5 TRANSPOSE,
    // 6 ROTATE_90, 7 TRANSVERSE, 8 ROTATE_270
    val expected = mapOf(1 to 0, 2 to 0, 3 to 180, 4 to 0, 5 to 90, 6 to 90, 7 to 270, 8 to 270)
    expected.forEach { (orientation, degrees) ->
      assertEquals(
          "orientation $orientation",
          degrees,
          ReferenceImageExif.rotationDegrees(orientation),
      )
    }
    assertEquals(0, ReferenceImageExif.rotationDegrees(0))
    assertEquals(0, ReferenceImageExif.rotationDegrees(99))
  }

  @Test
  fun `dimensions swap only for quarter-turn and transpose orientations`() {
    assertFalse(ReferenceImageExif.swapsDimensions(1))
    assertFalse(ReferenceImageExif.swapsDimensions(2))
    assertFalse(ReferenceImageExif.swapsDimensions(3))
    assertFalse(ReferenceImageExif.swapsDimensions(4))
    (5..8).forEach { assertTrue("orientation $it", ReferenceImageExif.swapsDimensions(it)) }
    assertFalse(ReferenceImageExif.swapsDimensions(0))

    assertEquals(
        ReferenceImageDimensions(3000, 4000),
        ReferenceImageExif.orientedDimensions(4000, 3000, 6),
    )
    assertEquals(
        ReferenceImageDimensions(3000, 4000),
        ReferenceImageExif.orientedDimensions(4000, 3000, 8),
    )
    assertEquals(
        ReferenceImageDimensions(4000, 3000),
        ReferenceImageExif.orientedDimensions(4000, 3000, 1),
    )
  }

  @Test
  fun `files without EXIF metadata report normal orientation`() {
    val file = tempFolder.newFile("plain.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

    assertEquals(1, ReferenceImageExif.readOrientation(file))
    assertEquals(1, ReferenceImageExif.readOrientation(File(tempFolder.root, "missing.jpg")))
  }
}
