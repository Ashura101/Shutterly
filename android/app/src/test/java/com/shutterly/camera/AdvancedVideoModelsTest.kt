package com.shutterly.camera

import com.shutterly.camera.capabilities.FloatRangeInfo
import com.shutterly.camera.capabilities.IntRangeInfo
import com.shutterly.camera.capabilities.LensCapabilityProfile
import com.shutterly.camera.capabilities.SizeInfo
import com.shutterly.camera.capabilities.VideoCapabilitiesSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedVideoModelsTest {

  @Test
  fun `filters supported video resolutions including 8K only when advertised`() {
    val no8kSummary =
        VideoCapabilitiesSummary(
            supportedQualities = listOf("UHD", "FHD", "HD", "SD"),
            supportedResolutions = listOf(SizeInfo(3840, 2160, 8.29), SizeInfo(1920, 1080, 2.07)),
            aeTargetFpsRanges = listOf(IntRangeInfo(24, 24), IntRangeInfo(30, 30), IntRangeInfo(60, 60)),
            supportedFrameRates = listOf(24, 30, 60),
            supportsVideoStabilization = true,
            supportsOpticalStabilization = true,
            supportedCodecs = listOf("H264", "HEVC"),
            supportedDynamicRangeProfiles = listOf("SDR", "HLG10", "HDR10"),
            supportsTenBitHdr = true,
        )
    val resolvedNo8k =
        VideoProfileResolver.resolve(
            cameraId = "0",
            requested = VideoConfig(resolution = VideoResolutionPreset.UHD_8K, fps = 60),
            profile = createProfile(no8kSummary, supportsOis = true),
        )
    assertFalse(resolvedNo8k.supportedResolutions.contains(VideoResolutionPreset.UHD_8K))
    assertEquals(VideoResolutionPreset.UHD_4K, resolvedNo8k.resolution)
    assertEquals(60, resolvedNo8k.fps)

    val with8kSummary =
        no8kSummary.copy(
            supportedResolutions =
                listOf(SizeInfo(7680, 4320, 33.18), SizeInfo(3840, 2160, 8.29)),
        )
    val resolved8k =
        VideoProfileResolver.resolve(
            cameraId = "0",
            requested = VideoConfig(resolution = VideoResolutionPreset.UHD_8K, fps = 60),
            profile = createProfile(with8kSummary, supportsOis = true),
        )
    assertTrue(resolved8k.supportedResolutions.contains(VideoResolutionPreset.UHD_8K))
    assertEquals(VideoResolutionPreset.UHD_8K, resolved8k.resolution)
    // 8K caps FPS below 60 when 8K high-speed is guarded
    assertEquals(30, resolved8k.fps)
  }

  @Test
  fun `enforces HDR and HEVC compatibility and degrades unsupported HDR profiles gracefully`() {
    val hdrCapableSummary =
        VideoCapabilitiesSummary(
            supportedQualities = listOf("UHD", "FHD"),
            supportedResolutions = listOf(SizeInfo(3840, 2160, 8.29)),
            aeTargetFpsRanges = listOf(IntRangeInfo(30, 30)),
            supportedFrameRates = listOf(30),
            supportedCodecs = listOf("H264", "HEVC"),
            supportedDynamicRangeProfiles = listOf("SDR", "HLG10"),
            supportsTenBitHdr = true,
        )

    // Requesting HDR10 + H264 degrades HDR10 -> HLG10 and forces HEVC
    val resolvedHdr =
        VideoProfileResolver.resolve(
            cameraId = "0",
            requested =
                VideoConfig(
                    codec = VideoCodec.H264,
                    hdrMode = VideoHdrMode.HDR10,
                ),
            profile = createProfile(hdrCapableSummary, supportsOis = false),
        )
    assertEquals(VideoHdrMode.HLG10, resolvedHdr.hdrMode)
    assertEquals(VideoCodec.HEVC, resolvedHdr.codec)

    // Without HEVC support, HDR is disabled cleanly back to SDR
    val noHevcSummary = hdrCapableSummary.copy(supportedCodecs = listOf("H264"))
    val resolvedNoHevc =
        VideoProfileResolver.resolve(
            cameraId = "0",
            requested = VideoConfig(codec = VideoCodec.HEVC, hdrMode = VideoHdrMode.HLG10),
            profile = createProfile(noHevcSummary, supportsOis = false),
        )
    assertEquals(VideoHdrMode.SDR, resolvedNoHevc.hdrMode)
    assertEquals(VideoCodec.H264, resolvedNoHevc.codec)
  }

  @Test
  fun `guards video stabilization modes and scales bitrate tiers deterministically`() {
    val eisOnlySummary =
        VideoCapabilitiesSummary(
            supportedQualities = listOf("FHD", "HD"),
            supportedResolutions = listOf(SizeInfo(1920, 1080, 2.07)),
            aeTargetFpsRanges = listOf(IntRangeInfo(24, 24), IntRangeInfo(30, 30)),
            supportedFrameRates = listOf(24, 30),
            supportsVideoStabilization = true,
            supportsOpticalStabilization = false,
            supportedCodecs = listOf("H264", "HEVC"),
            supportsTenBitHdr = false,
        )

    val resolvedEis =
        VideoProfileResolver.resolve(
            cameraId = "2",
            requested =
                VideoConfig(
                    resolution = VideoResolutionPreset.FHD_1080P,
                    fps = 24,
                    stabilizationMode = VideoStabilizationMode.OIS_EIS,
                    bitrateTier = VideoBitrateTier.PRO,
                    codec = VideoCodec.H264,
                ),
            profile = createProfile(eisOnlySummary, supportsOis = false),
        )
    assertEquals(VideoStabilizationMode.EIS, resolvedEis.stabilizationMode)
    assertEquals(
        listOf(VideoStabilizationMode.OFF, VideoStabilizationMode.EIS),
        resolvedEis.supportedStabilizationModes,
    )

    val lowBitrate =
        VideoProfileResolver.computeTargetBitrateBps(
            VideoResolutionPreset.UHD_4K,
            30,
            VideoBitrateTier.LOW,
            VideoCodec.H264,
        )
    val pro60Bitrate =
        VideoProfileResolver.computeTargetBitrateBps(
            VideoResolutionPreset.UHD_4K,
            60,
            VideoBitrateTier.PRO,
            VideoCodec.H264,
        )
    assertTrue(pro60Bitrate > lowBitrate)
  }

  private fun createProfile(
      videoSummary: VideoCapabilitiesSummary,
      supportsOis: Boolean,
  ): LensCapabilityProfile =
      LensCapabilityProfile(
          cameraId = "0",
          lensFacing = "BACK",
          listedInCameraIdList = true,
          isPhysicalOnly = false,
          isLogicalMultiCamera = false,
          physicalCameraIds = emptyList(),
          focalLengthsMm = listOf(5.4f),
          aperturesFNumber = listOf(1.8f),
          zoomRatioRange = FloatRangeInfo(1.0f, 10.0f),
          hasFlashUnit = true,
          supportsTorch = true,
          exposureCompensationRange = IntRangeInfo(-20, 20),
          exposureCompensationStep = 0.1,
          supportsExposureCompensation = true,
          minimumFocusDistanceDiopters = 10.0f,
          isFixedFocus = false,
          supportsAutoFocus = true,
          supportsRaw = true,
          supportsTenBitDynamicRange = videoSummary.supportsTenBitHdr,
          supportedExtensions = emptyList(),
          supportsOpticalStabilization = supportsOis,
          videoCapabilities = videoSummary,
      )
}
