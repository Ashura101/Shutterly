package com.shutterly.media

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.TimeZone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class MediaStoreMediaRepositoryTest {

  @get:Rule val tempFolder = TemporaryFolder()

  @Test
  fun `saveCapturedPhoto writes JPEG to MediaStore Pictures Shutterly, clears IS_PENDING, and returns thumbnail`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val sourceFile = tempFolder.newFile("raw_capture.jpg")
        sourceFile.writeBytes(ExifMetadataPreserverTest.MINIMAL_JPEG_BYTES)

        val contentResolver = mockk<ContentResolver>()
        val collectionUri = mockk<Uri>()
        val insertedUri = mockk<Uri>()
        every { insertedUri.toString() } returns "content://media/external/images/media/42"

        val recordedPutCalls = mutableListOf<Map<String, Any?>>()
        val capturedBytes = ByteArrayOutputStream()

        every { contentResolver.insert(collectionUri, any()) } returns insertedUri
        every { contentResolver.openOutputStream(insertedUri) } returns capturedBytes
        every { contentResolver.update(insertedUri, any(), null, null) } returns 1

        val thumbnailGenerator =
            object : ThumbnailGenerator {
              override suspend fun generateJpegThumbnail(
                  sourceFile: File,
                  displayName: String,
                  orientation: Int,
              ): ThumbnailResult =
                  ThumbnailResult(
                      uri = "file:///cache/thumbnails/${displayName}_thumb.jpg",
                      width = 360,
                      height = 270,
                      fileSizeBytes = 1234L,
                  )
            }

        val repository =
            MediaStoreMediaRepository(
                contentResolver = contentResolver,
                exifPreserver =
                    ExifMetadataPreserver(
                        timeZone = TimeZone.getTimeZone("UTC"),
                        documentFactory = ExifMetadataPreserverTest.FakeExifDocumentFactory(),
                    ),
                thumbnailGenerator = thumbnailGenerator,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                ioDispatcher = dispatcher,
                collectionUri = collectionUri,
                dimensionsReader = ImageDimensionsReader { 4080 to 3060 },
                contentValuesFactory = {
                  val map = linkedMapOf<String, Any?>()
                  recordedPutCalls.add(map)
                  mockContentValues(map)
                },
            )

        val saved =
            repository.saveCapturedPhoto(
                PhotoSaveRequest(
                    sourceFile = sourceFile,
                    displayName = "SHT_TEST_01.jpg",
                    capturedAtMs = 1_765_539_679_000L,
                    fallbackExif =
                        CapturedPhotoExifMetadata(
                            orientation = ExifInterface.ORIENTATION_ROTATE_90,
                            focalLengthMm = 5.4f,
                            apertureFNumber = 1.8f,
                            iso = 100,
                            exposureTimeNs = 10_000_000L,
                            make = "samsung",
                            model = "SM-S931B",
                        ),
                ),
            )

        assertEquals("content://media/external/images/media/42", saved.mediaUri)
        assertEquals("SHT_TEST_01.jpg", saved.displayName)
        assertEquals("Pictures/Shutterly", saved.relativePath)
        assertEquals("image/jpeg", saved.mimeType)
        assertEquals(4080, saved.width)
        assertEquals(3060, saved.height)
        assertEquals("file:///cache/thumbnails/SHT_TEST_01.jpg_thumb.jpg", saved.thumbnailUri)
        assertEquals(360, saved.thumbnailWidth)
        assertEquals(270, saved.thumbnailHeight)
        assertEquals(ExifInterface.ORIENTATION_ROTATE_90, saved.exif.orientation)
        assertEquals(100, saved.exif.iso)
        assertEquals("samsung", saved.exif.make)

        // Verify bytes written to MediaStore stream match the EXIF-enriched JPEG on disk
        assertArrayEquals(sourceFile.readBytes(), capturedBytes.toByteArray())

        // Verify insert ContentValues + IS_PENDING clear update
        assertEquals(2, recordedPutCalls.size)
        val insertValues = recordedPutCalls[0]
        assertEquals("SHT_TEST_01.jpg", insertValues[MediaStore.Images.Media.DISPLAY_NAME])
        assertEquals("image/jpeg", insertValues[MediaStore.Images.Media.MIME_TYPE])
        assertEquals("Pictures/Shutterly", insertValues[MediaStore.Images.Media.RELATIVE_PATH])
        assertEquals(1, insertValues[MediaStore.Images.Media.IS_PENDING])
        assertEquals(4080, insertValues[MediaStore.Images.Media.WIDTH])
        assertEquals(3060, insertValues[MediaStore.Images.Media.HEIGHT])

        val updateValues = recordedPutCalls[1]
        assertEquals(0, updateValues[MediaStore.Images.Media.IS_PENDING])
      }

  @Test
  fun `saveCapturedPhoto omits scoped storage columns on API 28 and deletes pending row on stream failure`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val sourceFile = tempFolder.newFile("raw_capture_p.jpg")
        sourceFile.writeBytes(ExifMetadataPreserverTest.MINIMAL_JPEG_BYTES)

        val contentResolver = mockk<ContentResolver>(relaxed = true)
        val collectionUri = mockk<Uri>()
        val insertedUri = mockk<Uri>()
        every { insertedUri.toString() } returns "content://media/external/images/media/99"

        val recordedPutCalls = mutableListOf<Map<String, Any?>>()
        every { contentResolver.insert(collectionUri, any()) } returns insertedUri
        every { contentResolver.openOutputStream(insertedUri) } returns null

        val repository =
            MediaStoreMediaRepository(
                contentResolver = contentResolver,
                exifPreserver =
                    ExifMetadataPreserver(
                        timeZone = TimeZone.getTimeZone("UTC"),
                        documentFactory = ExifMetadataPreserverTest.FakeExifDocumentFactory(),
                    ),
                thumbnailGenerator =
                    object : ThumbnailGenerator {
                      override suspend fun generateJpegThumbnail(
                          sourceFile: File,
                          displayName: String,
                          orientation: Int,
                      ): ThumbnailResult? = null
                    },
                sdkInt = Build.VERSION_CODES.P,
                ioDispatcher = dispatcher,
                collectionUri = collectionUri,
                dimensionsReader = ImageDimensionsReader { 4000 to 3000 },
                contentValuesFactory = {
                  val map = linkedMapOf<String, Any?>()
                  recordedPutCalls.add(map)
                  mockContentValues(map)
                },
            )

        var caught: MediaStorageException? = null
        try {
          repository.saveCapturedPhoto(PhotoSaveRequest(sourceFile = sourceFile))
        } catch (e: MediaStorageException) {
          caught = e
        }

        assertNotNull(caught)
        assertEquals(1, recordedPutCalls.size)
        assertFalse(recordedPutCalls[0].containsKey(MediaStore.Images.Media.RELATIVE_PATH))
        assertFalse(recordedPutCalls[0].containsKey(MediaStore.Images.Media.IS_PENDING))
        verify(exactly = 1) { contentResolver.delete(insertedUri, null, null) }
      }

  @Test
  fun `FileThumbnailGenerator writes thumbnail URI and prunes oldest cache files`() = runTest {
    val thumbsDir = tempFolder.newFolder("thumbnails")
    val source = tempFolder.newFile("photo.jpg")
    source.writeBytes(ExifMetadataPreserverTest.MINIMAL_JPEG_BYTES)

    val generator =
        FileThumbnailGenerator(
            thumbnailsDir = thumbsDir,
            maxDimensionPx = 360,
            maxCachedThumbnails = 2,
            bitmapProcessor =
                object : ThumbnailBitmapProcessor {
                  override fun createThumbnailFile(
                      sourceFile: File,
                      targetFile: File,
                      orientation: Int,
                      maxDimensionPx: Int,
                      jpegQuality: Int,
                  ): Pair<Int, Int> {
                    targetFile.parentFile?.mkdirs()
                    targetFile.writeBytes(byteArrayOf(1, 2, 3, 4))
                    return 360 to 270
                  }
                },
        )

    val t1 = generator.generateJpegThumbnail(source, "SHT_1.jpg", ExifInterface.ORIENTATION_NORMAL)
    File(thumbsDir, "SHT_1_thumb.jpg").setLastModified(1000L)
    val t2 = generator.generateJpegThumbnail(source, "SHT_2.jpg", ExifInterface.ORIENTATION_NORMAL)
    File(thumbsDir, "SHT_2_thumb.jpg").setLastModified(2000L)
    val t3 = generator.generateJpegThumbnail(source, "SHT_3.jpg", ExifInterface.ORIENTATION_NORMAL)

    assertNotNull(t1)
    assertNotNull(t2)
    assertNotNull(t3)
    assertTrue(t3!!.uri.startsWith("file:"))
    assertEquals(360, t3.width)
    assertEquals(270, t3.height)
    assertFalse(File(thumbsDir, "SHT_1_thumb.jpg").exists())
    assertTrue(File(thumbsDir, "SHT_2_thumb.jpg").exists())
    assertTrue(File(thumbsDir, "SHT_3_thumb.jpg").exists())
  }

  private fun mockContentValues(backingMap: MutableMap<String, Any?>): ContentValues {
    val cv = mockk<ContentValues>(relaxed = true)
    every { cv.put(any<String>(), any<String>()) } answers {
      backingMap[firstArg()] = secondArg<String?>()
    }
    every { cv.put(any<String>(), any<Int>()) } answers {
      backingMap[firstArg()] = secondArg<Int?>()
    }
    every { cv.put(any<String>(), any<Long>()) } answers {
      backingMap[firstArg()] = secondArg<Long?>()
    }
    return cv
  }
}
