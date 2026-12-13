package com.shutterly.media

import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileGuidedReferenceStorageTest {

  @get:Rule val tempFolder = TemporaryFolder()

  private class FakeImageDecoder(
      var dimensions: ReferenceImageDimensions? = ReferenceImageDimensions(4000, 3000)
  ) : ReferenceImageDecoder {
    var lastFile: File? = null

    override fun decodeDimensions(file: File): ReferenceImageDimensions? {
      lastFile = file
      if (!file.isFile || file.length() == 0L) return null
      return dimensions
    }
  }

  private class FakeThumbnailWriter(var writeThumbnail: Boolean = true) : ReferenceThumbnailWriter {
    var lastTarget: File? = null
    var lastMaxDimensionPx: Int = 0
    var lastJpegQuality: Int = 0

    override fun writeThumbnail(
        sourceFile: File,
        targetFile: File,
        maxDimensionPx: Int,
        jpegQuality: Int,
    ): ReferenceImageDimensions? {
      lastTarget = targetFile
      lastMaxDimensionPx = maxDimensionPx
      lastJpegQuality = jpegQuality
      if (!writeThumbnail) return null
      targetFile.parentFile?.mkdirs()
      targetFile.writeBytes(byteArrayOf(7, 7, 7))
      return ReferenceImageDimensions(512, 384)
    }
  }

  private fun storage(
      decoder: ReferenceImageDecoder = FakeImageDecoder(),
      writer: ReferenceThumbnailWriter = FakeThumbnailWriter(),
  ) = FileGuidedReferenceStorage(
      rootDir = File(tempFolder.root, "guided"),
      imageDecoder = decoder,
      thumbnailWriter = writer,
  )

  private fun sourceFile(name: String = "IMG_0001.jpg"): File =
      tempFolder.newFile(name).apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

  @Test
  fun `importReference copies bytes into an id-scoped folder and writes a thumbnail`() = runTest {
    val decoder = FakeImageDecoder()
    val writer = FakeThumbnailWriter()
    val storage = storage(decoder, writer)
    val source = sourceFile()
    val originalBytes = source.readBytes()

    val stored = storage.importReference(source, referenceId = "ref_1", title = "Night Shoot")

    val referenceDir = File(tempFolder.root, "guided/references/ref_1")
    val imageFile = File(referenceDir, "Night_Shoot.jpg")
    assertTrue(imageFile.isFile)
    assertArrayEquals(originalBytes, imageFile.readBytes())
    assertEquals(imageFile.toURI().toString(), stored.imageUri)
    assertEquals(File(referenceDir, "thumb.jpg").toURI().toString(), stored.thumbnailUri)
    assertEquals(4000, stored.widthPx)
    assertEquals(3000, stored.heightPx)
    assertEquals(4f / 3f, stored.aspectRatio, 0.0001f)
    assertEquals(512, writer.lastMaxDimensionPx)
    assertEquals(85, writer.lastJpegQuality)

    assertArrayEquals(originalBytes, source.readBytes())
  }

  @Test
  fun `importReference rejects missing sources and unreadable images without leaving artifacts`() =
      runTest {
        val storage = storage()

        val missing =
            runCatching {
                  storage.importReference(
                      File(tempFolder.root, "does-not-exist.jpg"),
                      referenceId = "ref_missing",
                      title = "Missing",
                  )
                }
                .exceptionOrNull()
        assertTrue(missing is IllegalArgumentException)

        val empty = tempFolder.newFile("empty.jpg")
        val unreadable =
            runCatching {
                  storage.importReference(empty, referenceId = "ref_empty", title = "Empty")
                }
                .exceptionOrNull()
        assertTrue(unreadable is MediaStorageException)
        assertFalse(File(tempFolder.root, "guided/references/ref_empty").exists())
      }

  @Test
  fun `importReference tolerates thumbnail failures while keeping the image copy`() = runTest {
    val storage = storage(writer = FakeThumbnailWriter(writeThumbnail = false))
    val source = sourceFile()

    val stored = storage.importReference(source, referenceId = "ref_2", title = "No Thumb")

    assertNull(stored.thumbnailUri)
    assertTrue(File(tempFolder.root, "guided/references/ref_2/No_Thumb.jpg").isFile)
  }

  @Test
  fun `deleteReference removes only the managed folder and never the original`() = runTest {
    val storage = storage()
    val source = sourceFile()
    storage.importReference(source, referenceId = "ref_3", title = "Delete Me")

    storage.deleteReference("ref_3")

    assertFalse(File(tempFolder.root, "guided/references/ref_3").exists())
    assertTrue(source.isFile)
    assertEquals(4L, source.length())

    // Deleting an unknown reference is a no-op.
    storage.deleteReference("ref_unknown")
  }

  @Test
  fun `file names are sanitized and bounded`() = runTest {
    val storage = storage()
    val source = sourceFile()

    val stored =
        storage.importReference(
            source,
            referenceId = "ref_4",
            title = "A very long / weird: name " + "x".repeat(80),
        )

    val imageName =
        File(tempFolder.root, "guided/references/ref_4")
            .listFiles()
            .orEmpty()
            .map { it.name }
            .first { it.endsWith(".jpg") && it != "thumb.jpg" }
    assertTrue(stored.imageUri.endsWith(imageName))
    assertTrue(imageName.length <= 48 + ".jpg".length)
    assertTrue(imageName.none { it in "/: " })
  }

  @Test
  fun `reference ids cannot escape the managed references directory`() = runTest {
    val storage = storage()
    val source = sourceFile()
    val siblingFile = File(tempFolder.root, "escape").apply { writeText("keep me") }

    listOf("../escape", "..", ".", "ref/1", "ref\\1", " ").forEach { invalidId ->
      val error =
          runCatching { storage.importReference(source, referenceId = invalidId, title = "Bad") }
              .exceptionOrNull()
      assertTrue("expected rejection for '$invalidId'", error is IllegalArgumentException)
    }

    // Deletion must be a no-op for unsafe ids rather than traversing out of the managed tree.
    storage.deleteReference("../escape")
    assertTrue(siblingFile.isFile)
    assertEquals("keep me", siblingFile.readText())
  }
}
