package com.shutterly.camera

import androidx.camera.core.DynamicRange
import androidx.camera.video.Quality
import com.shutterly.camera.capabilities.IntRangeInfo
import com.shutterly.camera.capabilities.LensCapabilityProfile
import com.shutterly.camera.capabilities.VideoCapabilitiesSummary
import kotlin.math.roundToInt

/** Supported target video capture resolution presets (capability-gated per camera). */
enum class VideoResolutionPreset(
    val wireName: String,
    val width: Int,
    val height: Int,
) {
  HD_720P("720P", 1280, 720),
  FHD_1080P("1080P", 1920, 1080),
  UHD_4K("4K", 3840, 2160),
  UHD_8K("8K", 7680, 4320);

  fun toCameraXQuality(): Quality =
      when (this) {
        HD_720P -> Quality.HD
        FHD_1080P -> Quality.FHD
        UHD_4K -> Quality.UHD
        UHD_8K -> Quality.HIGHEST
      }

  companion object {
    fun fromString(value: String?): VideoResolutionPreset {
      return when (value?.trim()?.uppercase()) {
        "720P", "HD", "720" -> HD_720P
        "1080P", "FHD", "1080" -> FHD_1080P
        "4K", "UHD", "2160P", "4K_UHD" -> UHD_4K
        "8K", "4320P", "8K_UHD" -> UHD_8K
        else ->
            throw IllegalArgumentException(
                "Unsupported video resolution '$value'. Expected one of: 720P, 1080P, 4K, 8K.",
            )
      }
    }
  }
}

/** Supported video encoder codecs. */
enum class VideoCodec(val mimeType: String) {
  H264("video/avc"),
  HEVC("video/hevc");

  companion object {
    fun fromString(value: String?): VideoCodec {
      return when (value?.trim()?.uppercase()) {
        "H264", "H.264", "AVC" -> H264
        "HEVC", "H265", "H.265" -> HEVC
        else ->
            throw IllegalArgumentException(
                "Unsupported video codec '$value'. Expected one of: H264, HEVC.",
            )
      }
    }
  }
}

/** Video encoding bitrate tiers scaled dynamically by resolution and frame rate. */
enum class VideoBitrateTier {
  LOW,
  STANDARD,
  HIGH,
  PRO;

  companion object {
    fun fromString(value: String?): VideoBitrateTier {
      val normalized = value?.trim()?.uppercase()
      return entries.firstOrNull { it.name == normalized }
          ?: throw IllegalArgumentException(
              "Unsupported video bitrate tier '$value'. Expected one of: LOW, STANDARD, HIGH, PRO.",
          )
    }
  }
}

/** Video stabilization modes combining CameraX EIS and Camera2 OIS. */
enum class VideoStabilizationMode {
  OFF,
  EIS,
  OIS,
  OIS_EIS;

  val enablesEis: Boolean
    get() = this == EIS || this == OIS_EIS

  val enablesOis: Boolean
    get() = this == OIS || this == OIS_EIS

  companion object {
    fun fromString(value: String?): VideoStabilizationMode {
      return when (value?.trim()?.uppercase()) {
        "OFF", "NONE" -> OFF
        "EIS", "STANDARD", "VIDEO" -> EIS
        "OIS", "OPTICAL" -> OIS
        "OIS_EIS", "BOTH", "HYBRID" -> OIS_EIS
        else ->
            throw IllegalArgumentException(
                "Unsupported video stabilization mode '$value'. Expected one of: OFF, EIS, OIS, OIS_EIS.",
            )
      }
    }
  }
}

/** Video dynamic range / 10-bit HDR modes. */
enum class VideoHdrMode {
  SDR,
  HLG10,
  HDR10;

  val isTenBitHdr: Boolean
    get() = this != SDR

  fun toDynamicRange(): DynamicRange =
      when (this) {
        SDR -> DynamicRange.SDR
        HLG10 -> DynamicRange.HLG_10_BIT
        HDR10 -> DynamicRange.HDR10_10_BIT
      }

  companion object {
    fun fromString(value: String?): VideoHdrMode {
      return when (value?.trim()?.uppercase()) {
        "SDR", "OFF", "NONE" -> SDR
        "HLG", "HLG10", "HLG_10_BIT" -> HLG10
        "HDR10", "HDR10_10_BIT" -> HDR10
        else ->
            throw IllegalArgumentException(
                "Unsupported video HDR mode '$value'. Expected one of: SDR, HLG10, HDR10.",
            )
      }
    }
  }
}

/** Requested advanced video configuration. */
data class VideoConfig(
    val resolution: VideoResolutionPreset = VideoResolutionPreset.UHD_4K,
    val fps: Int = DEFAULT_FPS,
    val stabilizationMode: VideoStabilizationMode = VideoStabilizationMode.EIS,
    val codec: VideoCodec = VideoCodec.H264,
    val bitrateTier: VideoBitrateTier = VideoBitrateTier.STANDARD,
    val hdrMode: VideoHdrMode = VideoHdrMode.SDR,
    val audioInputId: String = DEFAULT_AUDIO_INPUT_ID,
) {
  companion object {
    const val DEFAULT_FPS = 30
    const val DEFAULT_AUDIO_INPUT_ID = "auto"
    val SUPPORTED_FPS_OPTIONS = listOf(24, 30, 60)
  }
}

/** Partial update request for advanced video configuration. */
data class VideoConfigPatch(
    val resolution: VideoResolutionPreset? = null,
    val fps: Int? = null,
    val stabilizationMode: VideoStabilizationMode? = null,
    val codec: VideoCodec? = null,
    val bitrateTier: VideoBitrateTier? = null,
    val hdrMode: VideoHdrMode? = null,
    val audioInputId: String? = null,
)

/** Capability-gated, resolved video configuration and filtered options for the active camera. */
data class ResolvedVideoConfig(
    val cameraId: String? = null,
    val resolution: VideoResolutionPreset = VideoResolutionPreset.UHD_4K,
    val fps: Int = VideoConfig.DEFAULT_FPS,
    val targetFpsRange: IntRangeInfo = IntRangeInfo(VideoConfig.DEFAULT_FPS, VideoConfig.DEFAULT_FPS),
    val stabilizationMode: VideoStabilizationMode = VideoStabilizationMode.EIS,
    val codec: VideoCodec = VideoCodec.H264,
    val bitrateTier: VideoBitrateTier = VideoBitrateTier.STANDARD,
    val targetBitrateBps: Int = 45_000_000,
    val hdrMode: VideoHdrMode = VideoHdrMode.SDR,
    val audioInputId: String = VideoConfig.DEFAULT_AUDIO_INPUT_ID,
    val supportedResolutions: List<VideoResolutionPreset> =
        listOf(
            VideoResolutionPreset.HD_720P,
            VideoResolutionPreset.FHD_1080P,
            VideoResolutionPreset.UHD_4K,
        ),
    val supportedFrameRates: List<Int> = listOf(24, 30),
    val supportedStabilizationModes: List<VideoStabilizationMode> =
        listOf(VideoStabilizationMode.OFF, VideoStabilizationMode.EIS),
    val supportedCodecs: List<VideoCodec> = listOf(VideoCodec.H264, VideoCodec.HEVC),
    val supportedHdrModes: List<VideoHdrMode> = listOf(VideoHdrMode.SDR),
    val requiresStreamRebind: Boolean = false,
) {
  val hardwareKey: String
    get() = "$resolution:$fps:$stabilizationMode:$codec:$bitrateTier:$hdrMode"
}

/** Filters and resolves [VideoConfig] against queried hardware capabilities with safe fallbacks. */
internal object VideoProfileResolver {

  fun applyPatch(current: VideoConfig, patch: VideoConfigPatch): VideoConfig {
    val requestedFps =
        patch.fps?.also { fps ->
          require(fps in VideoConfig.SUPPORTED_FPS_OPTIONS) {
            "Unsupported video frame rate '$fps'. Expected one of: 24, 30, 60."
          }
        } ?: current.fps
    val requestedAudioId =
        patch.audioInputId?.trim()?.takeIf(String::isNotEmpty) ?: current.audioInputId
    return VideoConfig(
        resolution = patch.resolution ?: current.resolution,
        fps = requestedFps,
        stabilizationMode = patch.stabilizationMode ?: current.stabilizationMode,
        codec = patch.codec ?: current.codec,
        bitrateTier = patch.bitrateTier ?: current.bitrateTier,
        hdrMode = patch.hdrMode ?: current.hdrMode,
        audioInputId = requestedAudioId,
    )
  }

  fun resolve(
      cameraId: String?,
      requested: VideoConfig,
      profile: LensCapabilityProfile?,
  ): ResolvedVideoConfig {
    val videoCaps = profile?.videoCapabilities

    val supportedResolutions = resolveSupportedResolutions(videoCaps)
    val resolvedResolution =
        if (supportedResolutions.contains(requested.resolution)) {
          requested.resolution
        } else {
          // Pick the highest supported resolution at or below requested, or highest overall
          supportedResolutions
              .filter { it.width <= requested.resolution.width }
              .maxByOrNull { it.width }
              ?: supportedResolutions.last()
        }

    val supportedFrameRates = resolveSupportedFrameRates(videoCaps, resolvedResolution)
    val resolvedFps =
        if (supportedFrameRates.contains(requested.fps)) {
          requested.fps
        } else {
          supportedFrameRates.filter { it <= requested.fps }.maxOrNull()
              ?: supportedFrameRates.firstOrNull()
              ?: VideoConfig.DEFAULT_FPS
        }
    val targetFpsRange = resolveTargetFpsRange(resolvedFps, videoCaps)

    val supportedCodecs = resolveSupportedCodecs(videoCaps)
    val supportedHdrModes = resolveSupportedHdrModes(videoCaps, supportedCodecs)
    val resolvedHdrMode =
        when {
          supportedHdrModes.contains(requested.hdrMode) -> requested.hdrMode
          requested.hdrMode == VideoHdrMode.HDR10 && supportedHdrModes.contains(VideoHdrMode.HLG10) ->
              VideoHdrMode.HLG10
          else -> VideoHdrMode.SDR
        }

    // 10-bit HDR (HLG10 / HDR10) requires HEVC Main10; force HEVC when HDR is active.
    val resolvedCodec =
        if (resolvedHdrMode.isTenBitHdr && supportedCodecs.contains(VideoCodec.HEVC)) {
          VideoCodec.HEVC
        } else if (supportedCodecs.contains(requested.codec)) {
          requested.codec
        } else {
          supportedCodecs.first()
        }

    val supportedStabilization = resolveSupportedStabilizationModes(profile, videoCaps)
    val resolvedStabilization =
        when {
          supportedStabilization.contains(requested.stabilizationMode) -> requested.stabilizationMode
          requested.stabilizationMode == VideoStabilizationMode.OIS_EIS &&
              supportedStabilization.contains(VideoStabilizationMode.EIS) ->
              VideoStabilizationMode.EIS
          requested.stabilizationMode == VideoStabilizationMode.OIS_EIS &&
              supportedStabilization.contains(VideoStabilizationMode.OIS) ->
              VideoStabilizationMode.OIS
          requested.stabilizationMode == VideoStabilizationMode.OIS &&
              supportedStabilization.contains(VideoStabilizationMode.EIS) ->
              VideoStabilizationMode.EIS
          else -> VideoStabilizationMode.OFF
        }

    val targetBitrateBps =
        computeTargetBitrateBps(
            resolution = resolvedResolution,
            fps = resolvedFps,
            tier = requested.bitrateTier,
            codec = resolvedCodec,
        )

    return ResolvedVideoConfig(
        cameraId = cameraId,
        resolution = resolvedResolution,
        fps = resolvedFps,
        targetFpsRange = targetFpsRange,
        stabilizationMode = resolvedStabilization,
        codec = resolvedCodec,
        bitrateTier = requested.bitrateTier,
        targetBitrateBps = targetBitrateBps,
        hdrMode = resolvedHdrMode,
        audioInputId = requested.audioInputId,
        supportedResolutions = supportedResolutions,
        supportedFrameRates = supportedFrameRates,
        supportedStabilizationModes = supportedStabilization,
        supportedCodecs = supportedCodecs,
        supportedHdrModes = supportedHdrModes,
    )
  }

  fun resolveSupportedResolutions(
      videoCaps: VideoCapabilitiesSummary?,
  ): List<VideoResolutionPreset> {
    if (videoCaps == null) {
      return listOf(
          VideoResolutionPreset.HD_720P,
          VideoResolutionPreset.FHD_1080P,
          VideoResolutionPreset.UHD_4K,
      )
    }
    val qualities = videoCaps.supportedQualities.map { it.uppercase() }.toSet()
    val sizes = videoCaps.supportedResolutions
    val result = mutableListOf<VideoResolutionPreset>()
    if (qualities.contains("HD") || sizes.any { it.width >= 1280 && it.height >= 720 }) {
      result.add(VideoResolutionPreset.HD_720P)
    }
    if (qualities.contains("FHD") || sizes.any { it.width >= 1920 && it.height >= 1080 }) {
      result.add(VideoResolutionPreset.FHD_1080P)
    }
    if (qualities.contains("UHD") || sizes.any { it.width >= 3840 && it.height >= 2160 }) {
      result.add(VideoResolutionPreset.UHD_4K)
    }
    if (qualities.contains("8K") || sizes.any { it.width >= 7680 && it.height >= 4320 }) {
      result.add(VideoResolutionPreset.UHD_8K)
    }
    if (result.isEmpty()) {
      result.add(VideoResolutionPreset.FHD_1080P)
    }
    return result
  }

  fun resolveSupportedFrameRates(
      videoCaps: VideoCapabilitiesSummary?,
      resolution: VideoResolutionPreset,
  ): List<Int> {
    if (videoCaps == null) {
      return listOf(24, 30)
    }
    val aeRanges = videoCaps.aeTargetFpsRanges
    val hsRanges = videoCaps.highSpeedFpsRanges
    val rates = videoCaps.supportedFrameRates

    val supported = mutableListOf<Int>()
    if (24 in rates || aeRanges.any { it.min <= 24 && it.max >= 24 }) {
      supported.add(24)
    }
    if (30 in rates || aeRanges.any { it.min <= 30 && it.max >= 30 } || supported.isEmpty()) {
      supported.add(30)
    }
    val supports60 =
        resolution != VideoResolutionPreset.UHD_8K &&
            (60 in rates || aeRanges.any { it.max >= 60 } || hsRanges.any { it.max >= 60 })
    if (supports60) {
      supported.add(60)
    }
    return supported.distinct().sorted()
  }

  fun resolveTargetFpsRange(fps: Int, videoCaps: VideoCapabilitiesSummary?): IntRangeInfo {
    val ranges = videoCaps?.aeTargetFpsRanges.orEmpty()
    val exact = ranges.firstOrNull { it.min == fps && it.max == fps }
    if (exact != null) return exact
    val capped = ranges.filter { it.max == fps && it.min <= fps }.maxByOrNull { it.min }
    if (capped != null) return capped
    val enclosing = ranges.firstOrNull { it.min <= fps && it.max >= fps }
    if (enclosing != null && fps < 60) return IntRangeInfo(fps, fps)
    return IntRangeInfo(fps, fps)
  }

  fun resolveSupportedCodecs(videoCaps: VideoCapabilitiesSummary?): List<VideoCodec> {
    val raw = videoCaps?.supportedCodecs.orEmpty()
    if (raw.isEmpty()) {
      return listOf(VideoCodec.H264, VideoCodec.HEVC)
    }
    val mapped =
        raw.mapNotNull { name ->
          when (name.trim().uppercase()) {
            "H264", "AVC" -> VideoCodec.H264
            "HEVC", "H265" -> VideoCodec.HEVC
            else -> null
          }
        }.distinct()
    return mapped.ifEmpty { listOf(VideoCodec.H264) }
  }

  fun resolveSupportedHdrModes(
      videoCaps: VideoCapabilitiesSummary?,
      supportedCodecs: List<VideoCodec>,
  ): List<VideoHdrMode> {
    if (videoCaps == null || !videoCaps.supportsTenBitHdr || !supportedCodecs.contains(VideoCodec.HEVC)) {
      return listOf(VideoHdrMode.SDR)
    }
    val profiles = videoCaps.supportedDynamicRangeProfiles.map { it.uppercase() }.toSet()
    val modes = mutableListOf(VideoHdrMode.SDR)
    if (profiles.contains("HLG10") ||
        profiles.contains("HLG_10_BIT") ||
        profiles.none { it != "STANDARD" && it != "SDR" }) {
      modes.add(VideoHdrMode.HLG10)
    }
    if (profiles.contains("HDR10") ||
        profiles.contains("HDR10_10_BIT") ||
        profiles.contains("HDR10_PLUS")) {
      modes.add(VideoHdrMode.HDR10)
    }
    return modes.distinct()
  }

  fun resolveSupportedStabilizationModes(
      profile: LensCapabilityProfile?,
      videoCaps: VideoCapabilitiesSummary?,
  ): List<VideoStabilizationMode> {
    val eisSupported = videoCaps?.supportsVideoStabilization ?: false
    val oisSupported =
        (videoCaps?.supportsOpticalStabilization == true) ||
            (profile?.supportsOpticalStabilization == true)
    val modes = mutableListOf(VideoStabilizationMode.OFF)
    if (eisSupported) modes.add(VideoStabilizationMode.EIS)
    if (oisSupported) modes.add(VideoStabilizationMode.OIS)
    if (eisSupported && oisSupported) modes.add(VideoStabilizationMode.OIS_EIS)
    return modes
  }

  fun computeTargetBitrateBps(
      resolution: VideoResolutionPreset,
      fps: Int,
      tier: VideoBitrateTier,
      codec: VideoCodec,
  ): Int {
    val baseMbps =
        when (resolution) {
          VideoResolutionPreset.HD_720P ->
              when (tier) {
                VideoBitrateTier.LOW -> 5.0
                VideoBitrateTier.STANDARD -> 8.0
                VideoBitrateTier.HIGH -> 12.0
                VideoBitrateTier.PRO -> 18.0
              }
          VideoResolutionPreset.FHD_1080P ->
              when (tier) {
                VideoBitrateTier.LOW -> 10.0
                VideoBitrateTier.STANDARD -> 16.0
                VideoBitrateTier.HIGH -> 24.0
                VideoBitrateTier.PRO -> 35.0
              }
          VideoResolutionPreset.UHD_4K ->
              when (tier) {
                VideoBitrateTier.LOW -> 24.0
                VideoBitrateTier.STANDARD -> 45.0
                VideoBitrateTier.HIGH -> 65.0
                VideoBitrateTier.PRO -> 100.0
              }
          VideoResolutionPreset.UHD_8K ->
              when (tier) {
                VideoBitrateTier.LOW -> 60.0
                VideoBitrateTier.STANDARD -> 90.0
                VideoBitrateTier.HIGH -> 130.0
                VideoBitrateTier.PRO -> 180.0
              }
        }
    val fpsMultiplier = if (fps >= 60) 1.35 else if (fps <= 24) 0.9 else 1.0
    // HEVC achieves equivalent perceptual quality at ~25% lower bitrate for non-PRO tiers
    val codecMultiplier =
        if (codec == VideoCodec.HEVC && tier != VideoBitrateTier.PRO) 0.85 else 1.0
    return (baseMbps * fpsMultiplier * codecMultiplier * 1_000_000.0).roundToInt()
  }
}
