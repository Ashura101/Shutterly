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

  @Test
  fun `saveRecordedVideo writes MP4 to MediaStore Movies Shutterly, clears IS_PENDING, and generates thumbnail`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val sourceFile = tempFolder.newFile("recorded_clip.mp4")
        sourceFile.writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))

        val contentResolver = mockk<ContentResolver>()
        val imageCollectionUri = mockk<Uri>()
        val videoCollectionUri = mockk<Uri>()
        val insertedUri = mockk<Uri>()
        every { insertedUri.toString() } returns "content://media/external/video/media/77"

        val recordedPutCalls = mutableListOf<Map<String, Any?>>()
        val capturedBytes = ByteArrayOutputStream()

        every { contentResolver.insert(videoCollectionUri, any()) } returns insertedUri
        every { contentResolver.openOutputStream(insertedUri) } returns capturedBytes
        every { contentResolver.update(insertedUri, any(), null, null) } returns 1

        val thumbnailGenerator =
            object : ThumbnailGenerator {
              override suspend fun generateJpegThumbnail(
                  sourceFile: File,
                  displayName: String,
                  orientation: Int,
              ): ThumbnailResult? = null

              override suspend fun generateVideoThumbnail(
                  sourceFile: File,
                  displayName: String,
              ): ThumbnailResult =
                  ThumbnailResult(
                      uri = "file:///cache/thumbnails/${displayName}_thumb.jpg",
                      width = 360,
                      height = 202,
                      fileSizeBytes = 900L,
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
                collectionUri = imageCollectionUri,
                videoCollectionUri = videoCollectionUri,
                videoMetadataReader = VideoMetadataReader { VideoFileMetadata(1920, 1080, 4250L) },
                contentValuesFactory = {
                  val map = linkedMapOf<String, Any?>()
                  recordedPutCalls.add(map)
                  mockContentValues(map)
                },
            )

        val saved =
            repository.saveRecordedVideo(
                VideoSaveRequest(
                    sourceFile = sourceFile,
                    displayName = "SHT_VID_77.mp4",
                    recordedAtMs = 1_765_539_679_000L,
                    hasAudio = true,
                ),
            )

        assertEquals("content://media/external/video/media/77", saved.mediaUri)
        assertEquals("SHT_VID_77.mp4", saved.displayName)
        assertEquals("Movies/Shutterly", saved.relativePath)
        assertEquals("video/mp4", saved.mimeType)
        assertEquals(1920, saved.width)
        assertEquals(1080, saved.height)
        assertEquals(4250L, saved.durationMs)
        assertTrue(saved.hasAudio)
        assertEquals("file:///cache/thumbnails/SHT_VID_77.mp4_thumb.jpg", saved.thumbnailUri)
        assertEquals(360, saved.thumbnailWidth)
        assertEquals(202, saved.thumbnailHeight)

        assertArrayEquals(sourceFile.readBytes(), capturedBytes.toByteArray())
        assertEquals(2, recordedPutCalls.size)
        val insertValues = recordedPutCalls[0]
        assertEquals("SHT_VID_77.mp4", insertValues[MediaStore.Video.Media.DISPLAY_NAME])
        assertEquals("video/mp4", insertValues[MediaStore.Video.Media.MIME_TYPE])
        assertEquals("Movies/Shutterly", insertValues[MediaStore.Video.Media.RELATIVE_PATH])
        assertEquals(1, insertValues[MediaStore.Video.Media.IS_PENDING])
        assertEquals(4250L, insertValues[MediaStore.Video.Media.DURATION])
        assertEquals(1920, insertValues[MediaStore.Video.Media.WIDTH])
        assertEquals(1080, insertValues[MediaStore.Video.Media.HEIGHT])

        val updateValues = recordedPutCalls[1]
        assertEquals(0, updateValues[MediaStore.Video.Media.IS_PENDING])
      }

  @Test
  fun `saveRecordedVideo omits scoped storage columns on API 28 and deletes pending row on stream failure`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val sourceFile = tempFolder.newFile("recorded_clip_p.mp4")
        sourceFile.writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18))

        val contentResolver = mockk<ContentResolver>(relaxed = true)
        val videoCollectionUri = mockk<Uri>()
        val insertedUri = mockk<Uri>()
        every { insertedUri.toString() } returns "content://media/external/video/media/88"

        val recordedPutCalls = mutableListOf<Map<String, Any?>>()
        every { contentResolver.insert(videoCollectionUri, any()) } returns insertedUri
        every { contentResolver.openOutputStream(insertedUri) } returns null

        val repository =
            MediaStoreMediaRepository(
                contentResolver = contentResolver,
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
                collectionUri = mockk(),
                videoCollectionUri = videoCollectionUri,
                videoMetadataReader = VideoMetadataReader { VideoFileMetadata(1280, 720, 1500L) },
                contentValuesFactory = {
                  val map = linkedMapOf<String, Any?>()
                  recordedPutCalls.add(map)
                  mockContentValues(map)
                },
            )

        var caught: MediaStorageException? = null
        try {
          repository.saveRecordedVideo(VideoSaveRequest(sourceFile = sourceFile))
        } catch (e: MediaStorageException) {
          caught = e
        }

        assertNotNull(caught)
        assertEquals(1, recordedPutCalls.size)
        assertFalse(recordedPutCalls[0].containsKey(MediaStore.Video.Media.RELATIVE_PATH))
        assertFalse(recordedPutCalls[0].containsKey(MediaStore.Video.Media.IS_PENDING))
        verify(exactly = 1) { contentResolver.delete(insertedUri, null, null) }
      }

  @Test
  fun `FileThumbnailGenerator extracts video thumbnail URI and prunes oldest cache files`() =
      runTest {
        val thumbsDir = tempFolder.newFolder("video_thumbnails")
        val source = tempFolder.newFile("clip.mp4")
        source.writeBytes(byteArrayOf(0x01, 0x02, 0x03))

        val generator =
            FileThumbnailGenerator(
                thumbnailsDir = thumbsDir,
                maxDimensionPx = 360,
                maxCachedThumbnails = 1,
                videoThumbnailProcessor =
                    VideoThumbnailProcessor { _, targetFile, _, _ ->
                      targetFile.parentFile?.mkdirs()
                      targetFile.writeBytes(byteArrayOf(1, 2, 3))
                      360 to 202
                    },
            )

        val v1 = generator.generateVideoThumbnail(source, "SHT_V1.mp4")
        File(thumbsDir, "SHT_V1_thumb.jpg").setLastModified(1000L)
        val v2 = generator.generateVideoThumbnail(source, "SHT_V2.mp4")

        assertNotNull(v1)
        assertNotNull(v2)
        assertTrue(v2!!.uri.startsWith("file:"))
        assertEquals(360, v2.width)
        assertEquals(202, v2.height)
        assertFalse(File(thumbsDir, "SHT_V1_thumb.jpg").exists())
        assertTrue(File(thumbsDir, "SHT_V2_thumb.jpg").exists())
      }

  @Test
  fun `savePhotoPair persists JPEG and DNG with shared groupId and rolls back JPEG when DNG fails`() =
      runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val jpegFile = tempFolder.newFile("pair.jpg")
        val dngFile = tempFolder.newFile("pair.dng")
        jpegFile.writeBytes(ExifMetadataPreserverTest.MINIMAL_JPEG_BYTES)
        dngFile.writeBytes(byteArrayOf(0x49, 0x49, 0x2A, 0x00, 0x08, 0x00))

        val contentResolver = mockk<ContentResolver>()
        val collectionUri = mockk<Uri>()
        val jpegUri = mockk<Uri>()
        val dngUri = mockk<Uri>()
        every { jpegUri.toString() } returns "content://media/external/images/media/101"
        every { dngUri.toString() } returns "content://media/external/images/media/102"

        val putCalls = mutableListOf<Map<String, Any?>>()
        every { contentResolver.insert(collectionUri, any()) } returnsMany listOf(jpegUri, dngUri)
        every { contentResolver.openOutputStream(jpegUri) } returns ByteArrayOutputStream()
        every { contentResolver.openOutputStream(dngUri) } returns ByteArrayOutputStream()
        every { contentResolver.update(any(), any(), null, null) } returns 1
        every { contentResolver.delete(any(), null, null) } returns 1

        val exifFactory = ExifMetadataPreserverTest.FakeExifDocumentFactory()
        val repository =
            MediaStoreMediaRepository(
                contentResolver = contentResolver,
                exifPreserver =
                    ExifMetadataPreserver(
                        timeZone = TimeZone.getTimeZone("UTC"),
                        documentFactory = exifFactory,
                    ),
                thumbnailGenerator =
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
                              fileSizeBytes = 100L,
                          )
                    },
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                ioDispatcher = dispatcher,
                collectionUri = collectionUri,
                dimensionsReader = ImageDimensionsReader { 4080 to 3060 },
                contentValuesFactory = {
                  val map = linkedMapOf<String, Any?>()
                  putCalls.add(map)
                  mockContentValues(map)
                },
                uriParser = { raw ->
                  when (raw) {
                    jpegUri.toString() -> jpegUri
                    dngUri.toString() -> dngUri
                    else -> null
                  }
                },
            )

        val (savedJpeg, savedDng) =
            repository.savePhotoPair(
                primaryRequest =
                    PhotoSaveRequest(
                        sourceFile = jpegFile,
                        displayName = "SHT_PAIR.jpg",
                        mimeType = PhotoSaveRequest.MIME_TYPE_JPEG,
                        width = 4080,
                        height = 3060,
                        generateThumbnail = true,
                        captureGroupId = "group_1",
                    ),
                rawRequest =
                    PhotoSaveRequest(
                        sourceFile = dngFile,
                        displayName = "SHT_PAIR.dng",
                        mimeType = PhotoSaveRequest.MIME_TYPE_DNG,
                        width = 4080,
                        height = 3060,
                        generateThumbnail = false,
                        captureGroupId = "group_1",
                    ),
            )

        assertEquals("group_1", savedJpeg.captureGroupId)
        assertEquals("group_1", savedDng.captureGroupId)
        assertNotNull(savedJpeg.thumbnailUri)
        assertEquals(null, savedDng.thumbnailUri)
        assertEquals(PhotoSaveRequest.MIME_TYPE_DNG, savedDng.mimeType)
        assertEquals(0, exifFactory.open(dngFile).savedCount)

        // Verify rollback when DNG write fails
        every { contentResolver.insert(collectionUri, any()) } returnsMany listOf(jpegUri, dngUri)
        every { contentResolver.openOutputStream(jpegUri) } returns ByteArrayOutputStream()
        every { contentResolver.openOutputStream(dngUri) } returns null

        var pairFailure: Throwable? = null
        try {
          repository.savePhotoPair(
              primaryRequest = PhotoSaveRequest(sourceFile = jpegFile, displayName = "FAIL.jpg"),
              rawRequest =
                  PhotoSaveRequest(
                      sourceFile = dngFile,
                      displayName = "FAIL.dng",
                      mimeType = PhotoSaveRequest.MIME_TYPE_DNG,
                  ),
          )
        } catch (t: Throwable) {
          pairFailure = t
        }
        assertNotNull(pairFailure)
        verify(atLeast = 1) { contentResolver.delete(jpegUri, null, null) }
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
