package com.shutterly.bridge.guided

import io.mockk.mockk
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GuidedReferenceSourceOpenerTest {

  @get:Rule val tempFolder = TemporaryFolder()

  private fun opener() = AndroidGuidedReferenceSourceOpener(context = mockk(relaxed = true))

  @Test
  fun `opens absolute paths and file URIs as streams with display names`() {
    val source = File(tempFolder.root, "IMG_42.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
    val opener = opener()

    val fromPath = opener.open(source.absolutePath)
    assertArrayEquals(byteArrayOf(4, 5, 6), fromPath.inputStream.use { it.readBytes() })
    assertEquals("IMG_42.jpg", fromPath.displayName)

    val fromUri = opener.open(source.toURI().toString())
    assertArrayEquals(byteArrayOf(4, 5, 6), fromUri.inputStream.use { it.readBytes() })
    assertEquals("IMG_42.jpg", fromUri.displayName)
  }

  @Test
  fun `rejects blank, missing, and unsupported schemes`() {
    val opener = opener()

    assertTrue(runCatching { opener.open("   ") }.exceptionOrNull() is IllegalArgumentException)
    assertTrue(
        runCatching { opener.open(File(tempFolder.root, "missing.jpg").absolutePath) }
            .exceptionOrNull() is IOException,
    )
    assertTrue(
        runCatching { opener.open("https://example.com/image.jpg") }.exceptionOrNull() is
            IllegalArgumentException,
    )
  }
}
