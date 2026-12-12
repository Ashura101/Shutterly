import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type {
  CameraAspectRatio,
  CameraFlashMode,
  CameraTimerSeconds,
  VideoRecordingStatus,
} from '../../../native';
import {
  AspectIcon,
  colors,
  FlashIcon,
  formatDurationMs,
  GridIcon,
  IconButton,
  LevelIcon,
  PillControl,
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
  isRecording: boolean;
  recordingStatus: VideoRecordingStatus;
  displayRecordingDurationMs: number;
  orientationDegrees: number;
  onCycleFlash: () => void;
  onCycleTimer: () => void;
  onCycleAspect: () => void;
  onToggleGrid: () => void;
  onToggleLevel: () => void;
  onOpenDiagnostics: () => void;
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
  isRecording,
  recordingStatus,
  displayRecordingDurationMs,
  orientationDegrees,
  onCycleFlash,
  onCycleTimer,
  onCycleAspect,
  onToggleGrid,
  onToggleLevel,
  onOpenDiagnostics,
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
        </View>
      )}
    </View>
  );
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
});
