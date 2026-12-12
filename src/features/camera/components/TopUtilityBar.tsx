import React from 'react';
import { ScrollView, StyleSheet, Text, View } from 'react-native';
import type {
  AudioInputsSnapshot,
  CameraAspectRatio,
  CameraFlashMode,
  CameraTimerSeconds,
  MonitoringStatus,
  StillCaptureConfig,
  VideoConfig,
  VideoRecordingStatus,
} from '../../../native';
import {
  AspectIcon,
  colors,
  FlashIcon,
  formatDurationMs,
  GridIcon,
  HistogramIcon,
  IconButton,
  LevelIcon,
  MicIcon,
  PillControl,
  PresetsIcon,
  radii,
  SettingsSlidersIcon,
  spacing,
  TimerIcon,
  typography,
  zIndex,
} from '../../../shared';
import type { CameraCaptureMode } from '../types';

export type TopUtilityBarProps = {
  topInset: number;
  captureMode: CameraCaptureMode;
  flashMode: CameraFlashMode;
  hasFlashUnit: boolean;
  timerSeconds: CameraTimerSeconds;
  aspectRatio: CameraAspectRatio;
  gridEnabled: boolean;
  levelEnabled: boolean;
  isFixedFocus: boolean;
  isRecording: boolean;
  recordingStatus: VideoRecordingStatus;
  displayRecordingDurationMs: number;
  orientationDegrees: number;
  stillConfig: StillCaptureConfig;
  monitoringStatus: MonitoringStatus;
  videoConfig: VideoConfig;
  audioInputs: AudioInputsSnapshot;
  audioPermissionGranted: boolean;
  onCycleFlash: () => void;
  onCycleTimer: () => void;
  onCycleAspect: () => void;
  onToggleGrid: () => void;
  onToggleLevel: () => void;
  onOpenDiagnostics: () => void;
  onOpenFormatSheet: () => void;
  onToggleHistogram: () => void;
  onToggleFocusPeaking: () => void;
  onToggleZebra: () => void;
  onOpenPresets: () => void;
  onOpenVideoSettings: () => void;
};

export function TopUtilityBar({
  topInset,
  captureMode,
  flashMode,
  hasFlashUnit,
  timerSeconds,
  aspectRatio,
  gridEnabled,
  levelEnabled,
  isFixedFocus,
  isRecording,
  recordingStatus,
  displayRecordingDurationMs,
  orientationDegrees,
  stillConfig,
  monitoringStatus,
  videoConfig,
  audioInputs,
  audioPermissionGranted,
  onCycleFlash,
  onCycleTimer,
  onCycleAspect,
  onToggleGrid,
  onToggleLevel,
  onOpenDiagnostics,
  onOpenFormatSheet,
  onToggleHistogram,
  onToggleFocusPeaking,
  onToggleZebra,
  onOpenPresets,
  onOpenVideoSettings,
}: TopUtilityBarProps): React.JSX.Element {
  const flashBadge = !hasFlashUnit
    ? undefined
    : flashMode === 'OFF'
      ? undefined
      : flashMode === 'AUTO'
        ? 'A'
        : flashMode === 'TORCH'
          ? 'T'
          : 'ON';

  const timerBadge = timerSeconds > 0 ? `${timerSeconds}s` : undefined;
  const formatLabel = formatStillBadgeLabel(stillConfig);

  return (
    <View
      pointerEvents="box-none"
      style={[styles.wrapper, { paddingTop: topInset + spacing.sm }]}>
      <View style={styles.barRow}>
        <IconButton
          testID="top-flash-button"
          accessibilityLabel={`Flash mode ${hasFlashUnit ? flashMode : 'unavailable'}`}
          disabled={!hasFlashUnit}
          active={hasFlashUnit && flashMode !== 'OFF'}
          badgeText={flashBadge}
          orientationDegrees={orientationDegrees}
          icon={<FlashIcon mode={hasFlashUnit ? flashMode : 'OFF'} />}
          onPress={onCycleFlash}
        />

        <IconButton
          testID="top-timer-button"
          accessibilityLabel={`Timer ${timerSeconds === 0 ? 'Off' : `${timerSeconds} seconds`}`}
          disabled={captureMode === 'VIDEO' || isRecording}
          active={timerSeconds > 0}
          badgeText={timerBadge}
          orientationDegrees={orientationDegrees}
          icon={<TimerIcon active={timerSeconds > 0} />}
          onPress={onCycleTimer}
        />

        <IconButton
          testID="top-aspect-button"
          accessibilityLabel={`Aspect ratio ${aspectRatio}`}
          disabled={isRecording}
          orientationDegrees={orientationDegrees}
          icon={<AspectIcon ratio={aspectRatio} />}
          onPress={onCycleAspect}
        />

        <IconButton
          testID="top-grid-button"
          accessibilityLabel={`3x3 grid ${gridEnabled ? 'on' : 'off'}`}
          active={gridEnabled}
          orientationDegrees={orientationDegrees}
          icon={<GridIcon active={gridEnabled} />}
          onPress={onToggleGrid}
        />

        <IconButton
          testID="top-level-button"
          accessibilityLabel={`Horizon level ${levelEnabled ? 'on' : 'off'}`}
          active={levelEnabled}
          orientationDegrees={orientationDegrees}
          icon={<LevelIcon active={levelEnabled} />}
          onPress={onToggleLevel}
        />

        <IconButton
          testID="top-diagnostics-button"
          accessibilityLabel="Camera settings and hardware diagnostics"
          orientationDegrees={orientationDegrees}
          icon={<SettingsSlidersIcon />}
          onPress={onOpenDiagnostics}
        />
      </View>

      {/* Secondary Mode Utility Strip */}
      {captureMode === 'PRO' && (
        <ScrollView
          testID="pro-utility-strip"
          horizontal
          showsHorizontalScrollIndicator={false}
          contentContainerStyle={styles.secondaryStrip}>
          <PillControl
            testID="pro-format-button"
            compact
            selected={stillConfig.format !== 'JPEG'}
            tone={stillConfig.format !== 'JPEG' ? 'accent' : 'default'}
            label={formatLabel}
            onPress={onOpenFormatSheet}
            accessibilityLabel="Still capture format and resolution"
          />
          <PillControl
            testID="pro-histogram-toggle"
            compact
            selected={monitoringStatus.histogramEnabled}
            leftSlot={<HistogramIcon active={monitoringStatus.histogramEnabled} />}
            label="HIST"
            onPress={onToggleHistogram}
            accessibilityLabel="Toggle live histogram"
          />
          <PillControl
            testID="pro-peaking-toggle"
            compact
            disabled={isFixedFocus}
            selected={monitoringStatus.focusPeakingActive}
            label={isFixedFocus ? 'PEAK FF' : 'PEAK'}
            onPress={onToggleFocusPeaking}
            accessibilityLabel={
              isFixedFocus
                ? 'Focus peaking disabled on fixed-focus lens'
                : 'Toggle focus peaking'
            }
          />
          <PillControl
            testID="pro-zebra-toggle"
            compact
            selected={monitoringStatus.zebraEnabled}
            label={`ZEBRA ${Math.round(monitoringStatus.zebraThreshold * 100)}%`}
            onPress={onToggleZebra}
            accessibilityLabel="Toggle zebra exposure warnings"
          />
          <PillControl
            testID="pro-presets-button"
            compact
            leftSlot={<PresetsIcon />}
            label="PRESETS"
            onPress={onOpenPresets}
            accessibilityLabel="Open custom shooting presets"
          />
        </ScrollView>
      )}

      {captureMode === 'VIDEO' && (
        <ScrollView
          testID="video-utility-strip"
          horizontal
          showsHorizontalScrollIndicator={false}
          contentContainerStyle={styles.secondaryStrip}>
          <PillControl
            testID="video-settings-button"
            compact
            disabled={isRecording}
            tone={videoConfig.hdrMode !== 'SDR' ? 'accent' : 'default'}
            label={`${videoConfig.resolution} • ${videoConfig.fps}fps • ${videoConfig.codec}${videoConfig.hdrMode !== 'SDR' ? ` • ${videoConfig.hdrMode}` : ''}`}
            onPress={onOpenVideoSettings}
            accessibilityLabel="Open advanced video settings"
          />
          <PillControl
            testID="video-audio-button"
            compact
            disabled={isRecording}
            tone={audioInputs.hasExternalMic ? 'success' : 'default'}
            leftSlot={<MicIcon muted={!audioPermissionGranted} />}
            label={
              !audioPermissionGranted
                ? 'Silent'
                : audioInputs.activeInputName
            }
            onPress={onOpenVideoSettings}
            accessibilityLabel="Select video audio input"
          />
        </ScrollView>
      )}

      {recordingStatus.isRecording && (
        <View style={styles.recordingStatusRow}>
          <PillControl
            testID="recording-timer-pill"
            tone={recordingStatus.isPaused ? 'accent' : 'danger'}
            selected={!recordingStatus.isPaused}
            label={`${recordingStatus.isPaused ? 'PAUSED ' : ''}${formatDurationMs(displayRecordingDurationMs)}`}
            leftSlot={
              <View
                style={[
                  styles.recDot,
                  recordingStatus.isPaused && styles.recDotPaused,
                ]}
              />
            }
          />
          {recordingStatus.mutedFallback && (
            <View testID="recording-muted-badge" style={styles.mutedBadge}>
              <Text style={styles.mutedBadgeText}>SILENT (NO MIC)</Text>
            </View>
          )}
          {!recordingStatus.mutedFallback &&
            recordingStatus.activeAudioInputName != null && (
              <View
                testID="recording-audio-source-badge"
                style={styles.audioSourceBadge}>
                <Text style={styles.audioSourceText}>
                  {recordingStatus.activeAudioInputName}
                </Text>
              </View>
            )}
        </View>
      )}
    </View>
  );
}

function formatStillBadgeLabel(config: StillCaptureConfig): string {
  const fmt = config.format === 'JPEG_RAW' ? 'JPG+RAW' : config.format;
  if (config.targetResolution) {
    return `${fmt} • ${config.targetResolution.megapixels.toFixed(1)}MP`;
  }
  return fmt;
}

const styles = StyleSheet.create({
  wrapper: {
    position: 'absolute',
    top: 0,
    left: 0,
    right: 0,
    paddingHorizontal: spacing.md,
    zIndex: zIndex.hud,
    gap: spacing.sm,
  },
  barRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    backgroundColor: colors.scrim,
    borderRadius: radii.pill,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderWidth: 1,
    borderColor: colors.glassBorder,
  },
  secondaryStrip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: 2,
  },
  recordingStatusRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.sm,
  },
  recDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    backgroundColor: colors.textPrimary,
  },
  recDotPaused: {
    backgroundColor: colors.accentBright,
  },
  mutedBadge: {
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.warning,
    paddingHorizontal: spacing.sm,
    paddingVertical: 4,
  },
  mutedBadgeText: {
    ...typography.caption,
    color: colors.warning,
    fontWeight: '700',
  },
  audioSourceBadge: {
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.success,
    paddingHorizontal: spacing.sm,
    paddingVertical: 4,
  },
  audioSourceText: {
    ...typography.caption,
    color: colors.success,
    fontWeight: '700',
  },
});