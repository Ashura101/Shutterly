import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type {
  AudioInputsSnapshot,
  VideoBitrateTier,
  VideoCodec,
  VideoConfig,
  VideoConfigPatch,
  VideoFrameRateOption,
  VideoHdrMode,
  VideoResolutionPreset,
  VideoStabilizationMode,
} from '../../../native';
import {
  BottomSheetModal,
  colors,
  formatBitrateBps,
  PillControl,
  radii,
  spacing,
  typography,
} from '../../../shared';

export type VideoSettingsModalProps = {
  visible: boolean;
  onClose: () => void;
  videoConfig: VideoConfig;
  audioInputs: AudioInputsSnapshot;
  isRecording: boolean;
  onUpdateVideoConfig: (patch: VideoConfigPatch) => void;
  onResetVideoConfig: () => void;
  onSelectAudioInput: (inputId: string) => void;
};

const ALL_RESOLUTIONS: ReadonlyArray<VideoResolutionPreset> = [
  '720P',
  '1080P',
  '4K',
  '8K',
];
const ALL_FPS: ReadonlyArray<VideoFrameRateOption> = [24, 30, 60];
const ALL_STABILIZATION: ReadonlyArray<{
  mode: VideoStabilizationMode;
  label: string;
}> = [
  { mode: 'OFF', label: 'Off' },
  { mode: 'EIS', label: 'EIS' },
  { mode: 'OIS', label: 'OIS' },
  { mode: 'OIS_EIS', label: 'OIS + EIS' },
];
const ALL_CODECS: ReadonlyArray<{ codec: VideoCodec; label: string }> = [
  { codec: 'H264', label: 'H.264' },
  { codec: 'HEVC', label: 'HEVC (H.265)' },
];
const ALL_BITRATES: ReadonlyArray<VideoBitrateTier> = [
  'LOW',
  'STANDARD',
  'HIGH',
  'PRO',
];
const ALL_HDR: ReadonlyArray<{ mode: VideoHdrMode; label: string }> = [
  { mode: 'SDR', label: 'SDR 8-bit' },
  { mode: 'HLG10', label: 'HLG 10-bit' },
  { mode: 'HDR10', label: 'HDR10 10-bit' },
];

/**
 * Capability-gated Advanced Video Settings & External Audio Input selector sheet.
 */
export function VideoSettingsModal({
  visible,
  onClose,
  videoConfig,
  audioInputs,
  isRecording,
  onUpdateVideoConfig,
  onResetVideoConfig,
  onSelectAudioInput,
}: VideoSettingsModalProps): React.JSX.Element {
  const hdrForcesHevc = videoConfig.hdrMode !== 'SDR';

  return (
    <BottomSheetModal
      visible={visible}
      testID="video-settings-modal"
      closeTestID="close-video-settings-button"
      title="Advanced Video Settings"
      subtitle={`${videoConfig.resolution} • ${videoConfig.fps}fps • ${formatBitrateBps(videoConfig.targetBitrateBps)}`}
      headerRight={
        <PillControl
          testID="reset-video-settings-button"
          compact
          disabled={isRecording}
          label="Reset"
          onPress={onResetVideoConfig}
        />
      }
      onClose={onClose}>
      {isRecording && (
        <View style={styles.warningCard}>
          <Text style={styles.warningText}>
            Stop active recording before changing video hardware settings.
          </Text>
        </View>
      )}

      {/* Resolution & Frame Rate */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Resolution</Text>
        <View style={styles.optionsWrap}>
          {ALL_RESOLUTIONS.map(res => {
            const supported = videoConfig.supportedResolutions.includes(res);
            return (
              <PillControl
                key={res}
                testID={`video-resolution-${res.toLowerCase()}`}
                compact
                disabled={isRecording || !supported}
                selected={videoConfig.resolution === res}
                label={res}
                onPress={() => {
                  onUpdateVideoConfig({ resolution: res });
                }}
              />
            );
          })}
        </View>

        <Text style={[styles.cardTitle, styles.sectionGap]}>Frame Rate</Text>
        <View style={styles.optionsWrap}>
          {ALL_FPS.map(fps => {
            const supported = videoConfig.supportedFrameRates.includes(fps);
            return (
              <PillControl
                key={fps}
                testID={`video-fps-${fps}`}
                compact
                disabled={isRecording || !supported}
                selected={videoConfig.fps === fps}
                label={`${fps} fps`}
                onPress={() => {
                  onUpdateVideoConfig({ fps });
                }}
              />
            );
          })}
        </View>
      </View>

      {/* Stabilization & HDR */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Video Stabilization</Text>
        <View style={styles.optionsWrap}>
          {ALL_STABILIZATION.map(item => {
            const supported = videoConfig.supportedStabilizationModes.includes(
              item.mode,
            );
            return (
              <PillControl
                key={item.mode}
                testID={`video-stab-${item.mode.toLowerCase()}`}
                compact
                disabled={isRecording || !supported}
                selected={videoConfig.stabilizationMode === item.mode}
                label={item.label}
                onPress={() => {
                  onUpdateVideoConfig({ stabilizationMode: item.mode });
                }}
              />
            );
          })}
        </View>

        <Text style={[styles.cardTitle, styles.sectionGap]}>
          Dynamic Range (10-bit HDR)
        </Text>
        <View style={styles.optionsWrap}>
          {ALL_HDR.map(item => {
            const supported = videoConfig.supportedHdrModes.includes(item.mode);
            return (
              <PillControl
                key={item.mode}
                testID={`video-hdr-${item.mode.toLowerCase()}`}
                compact
                disabled={isRecording || !supported}
                selected={videoConfig.hdrMode === item.mode}
                label={item.label}
                onPress={() => {
                  onUpdateVideoConfig({ hdrMode: item.mode });
                }}
              />
            );
          })}
        </View>
        {videoConfig.supportedHdrModes.length <= 1 && (
          <Text style={styles.hintText}>
            10-bit HDR is unsupported on the active camera.
          </Text>
        )}
      </View>

      {/* Codec & Bitrate */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Codec & Bitrate Tier</Text>
        <View style={styles.optionsWrap}>
          {ALL_CODECS.map(item => {
            const supported = videoConfig.supportedCodecs.includes(item.codec);
            const blockedByHdr = hdrForcesHevc && item.codec === 'H264';
            return (
              <PillControl
                key={item.codec}
                testID={`video-codec-${item.codec.toLowerCase()}`}
                compact
                disabled={isRecording || !supported || blockedByHdr}
                selected={videoConfig.codec === item.codec}
                label={item.label}
                onPress={() => {
                  onUpdateVideoConfig({ codec: item.codec });
                }}
              />
            );
          })}
        </View>
        {hdrForcesHevc && (
          <Text style={styles.hintText}>
            10-bit HDR requires HEVC Main10 encoding.
          </Text>
        )}

        <View style={styles.optionsWrap}>
          {ALL_BITRATES.map(tier => (
            <PillControl
              key={tier}
              testID={`video-bitrate-${tier.toLowerCase()}`}
              compact
              disabled={isRecording}
              selected={videoConfig.bitrateTier === tier}
              label={tier}
              onPress={() => {
                onUpdateVideoConfig({ bitrateTier: tier });
              }}
            />
          ))}
        </View>
        <Text testID="video-target-bitrate-readout" style={styles.bitrateText}>
          Target bitrate: {formatBitrateBps(videoConfig.targetBitrateBps)}
        </Text>
      </View>

      {/* Audio Input Routing */}
      <View style={styles.card}>
        <View style={styles.audioHeader}>
          <Text style={styles.cardTitle}>Audio Input</Text>
          <Text style={styles.activeAudioBadge}>
            {audioInputs.activeInputName} ({audioInputs.activeInputType})
          </Text>
        </View>
        <View style={styles.optionsWrap}>
          <PillControl
            testID="audio-input-auto"
            compact
            disabled={isRecording}
            selected={videoConfig.audioInputId === 'auto'}
            label="Auto (External Priority)"
            onPress={() => {
              onSelectAudioInput('auto');
            }}
          />
          {audioInputs.devices.map(device => (
            <PillControl
              key={device.id}
              testID={`audio-input-${device.id}`}
              compact
              disabled={isRecording}
              selected={
                videoConfig.audioInputId === device.id ||
                (videoConfig.audioInputId === 'auto' &&
                  audioInputs.activeInputId === device.id)
              }
              label={`${device.name}${device.isExternal ? ` [${device.type}]` : ''}`}
              onPress={() => {
                onSelectAudioInput(device.id);
              }}
            />
          ))}
        </View>
        {audioInputs.fallbackToBuiltin && (
          <Text testID="audio-fallback-notice" style={styles.warningText}>
            Selected external mic unavailable — falling back to built-in mic.
          </Text>
        )}
      </View>
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  card: {
    backgroundColor: colors.surfaceMuted,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
    padding: spacing.md,
    gap: spacing.sm,
  },
  warningCard: {
    backgroundColor: colors.warningScrim,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.warning,
    padding: spacing.sm,
  },
  cardTitle: {
    ...typography.subtitle,
    color: colors.textPrimary,
  },
  sectionGap: {
    marginTop: spacing.xs,
  },
  optionsWrap: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
  },
  hintText: {
    ...typography.caption,
    color: colors.textMuted,
  },
  bitrateText: {
    ...typography.monoChip,
    color: colors.accentBright,
  },
  audioHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
  },
  activeAudioBadge: {
    ...typography.caption,
    color: colors.success,
    fontWeight: '600',
  },
  warningText: {
    ...typography.caption,
    color: colors.warning,
  },
});