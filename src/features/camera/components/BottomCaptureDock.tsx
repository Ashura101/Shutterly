import React from 'react';
import { Image, Pressable, StyleSheet, Text, View } from 'react-native';
import type { VideoRecordingStatus } from '../../../native';
import {
  colors,
  FlipCameraIcon,
  formatDurationMs,
  IconButton,
  PauseIcon,
  PillControl,
  PlayIcon,
  radii,
  RotationAwareIcon,
  spacing,
  toFileUri,
  typography,
  zIndex,
} from '../../../shared';
import { formatZoomChipLabel } from '../cameraGeometry';
import type {
  CameraCaptureMode,
  LatestCaptureItem,
  LensPresetOption,
} from '../types';

export type BottomCaptureDockProps = {
  bottomInset: number;
  captureMode: CameraCaptureMode;
  lensPresets: LensPresetOption[];
  activePresetId: string | null;
  zoomRatio: number;
  isFixedFocus: boolean;
  isPreviewActive: boolean;
  isCapturing: boolean;
  countdownRemaining: number | null;
  recordingStatus: VideoRecordingStatus;
  latestCapture: LatestCaptureItem | null;
  orientationDegrees: number;
  onSelectPreset: (preset: LensPresetOption) => void;
  onSelectMode: (mode: CameraCaptureMode) => void;
  onPressCapture: () => void;
  onTogglePauseResume: () => void;
  onFlipCamera: () => void;
  onOpenLatestCapture: () => void;
};

export function BottomCaptureDock({
  bottomInset,
  captureMode,
  lensPresets,
  activePresetId,
  zoomRatio,
  isFixedFocus,
  isPreviewActive,
  isCapturing,
  countdownRemaining,
  recordingStatus,
  latestCapture,
  orientationDegrees,
  onSelectPreset,
  onSelectMode,
  onPressCapture,
  onTogglePauseResume,
  onFlipCamera,
  onOpenLatestCapture,
}: BottomCaptureDockProps): React.JSX.Element {
  const isRecording = recordingStatus.isRecording;
  const isCountdownActive = countdownRemaining != null;
  const disableModeSwitch = isRecording || isCapturing || isCountdownActive;
  const disableFlip = isRecording || isCapturing || isCountdownActive;
  const disableCapture =
    !isPreviewActive || (captureMode === 'PHOTO' && isCapturing);

  const thumbnailUri =
    latestCapture?.result.thumbnailUri ?? latestCapture?.result.mediaUri;

  return (
    <View
      pointerEvents="box-none"
      style={[
        styles.wrapper,
        { paddingBottom: Math.max(bottomInset, spacing.md) + spacing.sm },
      ]}>
      {/* Lens / Zoom Chips */}
      <View style={styles.lensRow}>
        {lensPresets.map(preset => {
          const isSelected = activePresetId === preset.id;
          return (
            <PillControl
              key={preset.id}
              testID={`lens-preset-${preset.id}`}
              compact
              selected={isSelected}
              disabled={isCapturing || isCountdownActive}
              label={preset.label}
              onPress={() => {
                onSelectPreset(preset);
              }}
              accessibilityLabel={`Zoom preset ${preset.label}`}
            />
          );
        })}
        {activePresetId == null && (
          <PillControl
            testID="lens-custom-zoom-chip"
            compact
            selected
            label={formatZoomChipLabel(zoomRatio)}
            accessibilityLabel={`Current zoom ${formatZoomChipLabel(zoomRatio)}`}
          />
        )}
        {isFixedFocus && (
          <View testID="fixed-focus-indicator" style={styles.fixedFocusPill}>
            <Text style={styles.fixedFocusText}>FF</Text>
          </View>
        )}
      </View>

      {/* Photo / Video Mode Toggle */}
      <View style={styles.modeRow}>
        <PillControl
          testID="mode-photo-button"
          compact
          selected={captureMode === 'PHOTO'}
          disabled={disableModeSwitch}
          label="PHOTO"
          onPress={() => {
            onSelectMode('PHOTO');
          }}
          accessibilityLabel="Photo mode"
        />
        <PillControl
          testID="mode-video-button"
          compact
          selected={captureMode === 'VIDEO'}
          disabled={disableModeSwitch}
          tone={captureMode === 'VIDEO' ? 'accent' : 'default'}
          label="VIDEO"
          onPress={() => {
            onSelectMode('VIDEO');
          }}
          accessibilityLabel="Video mode"
        />
      </View>

      {/* Primary Capture Row */}
      <View style={styles.captureRow}>
        {/* Left Slot: Pause/Resume during video recording, else Latest Capture Thumbnail */}
        <View style={styles.sideSlot}>
          {isRecording ? (
            <IconButton
              testID="record-pause-resume-button"
              size="lg"
              active={recordingStatus.isPaused}
              orientationDegrees={orientationDegrees}
              accessibilityLabel={
                recordingStatus.isPaused
                  ? 'Resume recording'
                  : 'Pause recording'
              }
              icon={recordingStatus.isPaused ? <PlayIcon /> : <PauseIcon />}
              onPress={onTogglePauseResume}
            />
          ) : (
            <Pressable
              testID="latest-capture-thumbnail"
              disabled={!latestCapture}
              onPress={onOpenLatestCapture}
              accessibilityRole="button"
              accessibilityLabel={
                latestCapture
                  ? 'Open latest capture preview'
                  : 'No captures yet'
              }
              style={({ pressed }) => [
                styles.thumbnailFrame,
                !latestCapture && styles.thumbnailEmpty,
                pressed && latestCapture && styles.pressed,
              ]}>
              <RotationAwareIcon
                orientationDegrees={orientationDegrees}
                style={styles.thumbnailInner}>
                {thumbnailUri ? (
                  <>
                    <Image
                      testID="latest-capture-thumbnail-image"
                      source={{ uri: toFileUri(thumbnailUri) }}
                      style={styles.thumbnailImage}
                      resizeMode="cover"
                    />
                    {latestCapture?.kind === 'video' && (
                      <View style={styles.videoBadge}>
                        <Text style={styles.videoBadgeText}>
                          {formatDurationMs(latestCapture.result.durationMs)}
                        </Text>
                      </View>
                    )}
                  </>
                ) : (
                  <View style={styles.thumbnailPlaceholderDot} />
                )}
              </RotationAwareIcon>
            </Pressable>
          )}
        </View>

        {/* Center Slot: Shutter / Record / Stop Button */}
        <Pressable
          testID="shutter-button"
          disabled={disableCapture}
          onPress={onPressCapture}
          accessibilityRole="button"
          accessibilityLabel={
            isCountdownActive
              ? 'Cancel shutter timer'
              : captureMode === 'VIDEO'
                ? isRecording
                  ? 'Stop video recording'
                  : 'Start video recording'
                : 'Capture photo'
          }
          accessibilityState={{ disabled: disableCapture }}
          style={({ pressed }) => [
            styles.shutterOuter,
            disableCapture && styles.shutterDisabled,
            pressed && !disableCapture && styles.shutterPressed,
          ]}>
          {isCountdownActive ? (
            <View style={styles.shutterCountdownCore}>
              <Text style={styles.shutterCountdownText}>
                {countdownRemaining}
              </Text>
            </View>
          ) : captureMode === 'VIDEO' ? (
            <View
              testID="shutter-video-core"
              style={
                isRecording ? styles.shutterStopSquare : styles.shutterRecordDot
              }
            />
          ) : (
            <View testID="shutter-photo-core" style={styles.shutterPhotoCore} />
          )}
        </Pressable>

        {/* Right Slot: Front / Rear Camera Flip */}
        <View style={styles.sideSlot}>
          <IconButton
            testID="flip-camera-button"
            size="lg"
            disabled={disableFlip}
            orientationDegrees={orientationDegrees}
            accessibilityLabel="Switch front or rear camera"
            icon={<FlipCameraIcon />}
            onPress={onFlipCamera}
          />
        </View>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  wrapper: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 0,
    backgroundColor: colors.scrim,
    paddingTop: spacing.md,
    paddingHorizontal: spacing.lg,
    gap: spacing.md,
    zIndex: zIndex.hud,
  },
  lensRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.sm,
  },
  fixedFocusPill: {
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    paddingHorizontal: spacing.sm,
    paddingVertical: 3,
  },
  fixedFocusText: {
    ...typography.caption,
    fontSize: 10,
    color: colors.textSecondary,
    fontWeight: '700',
  },
  modeRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.sm,
  },
  captureRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: spacing.sm,
  },
  sideSlot: {
    width: 60,
    alignItems: 'center',
    justifyContent: 'center',
  },
  thumbnailFrame: {
    width: 50,
    height: 50,
    borderRadius: radii.md,
    borderWidth: 1.5,
    borderColor: colors.glassBorder,
    backgroundColor: colors.surface,
    overflow: 'hidden',
  },
  thumbnailEmpty: {
    opacity: 0.55,
  },
  thumbnailInner: {
    width: '100%',
    height: '100%',
    alignItems: 'center',
    justifyContent: 'center',
  },
  thumbnailImage: {
    width: '100%',
    height: '100%',
  },
  thumbnailPlaceholderDot: {
    width: 14,
    height: 14,
    borderRadius: 7,
    borderWidth: 1.5,
    borderColor: colors.textMuted,
  },
  videoBadge: {
    position: 'absolute',
    left: 2,
    right: 2,
    bottom: 2,
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.xs,
    paddingHorizontal: 3,
    alignItems: 'center',
  },
  videoBadgeText: {
    ...typography.caption,
    fontSize: 9,
    lineHeight: 11,
    color: colors.textPrimary,
    fontVariant: ['tabular-nums'],
  },
  shutterOuter: {
    width: 78,
    height: 78,
    borderRadius: 39,
    borderWidth: 4,
    borderColor: colors.shutterRing,
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: 'rgba(0, 0, 0, 0.25)',
  },
  shutterDisabled: {
    opacity: 0.45,
  },
  shutterPressed: {
    transform: [{ scale: 0.94 }],
  },
  shutterPhotoCore: {
    width: 62,
    height: 62,
    borderRadius: 31,
    backgroundColor: colors.shutterWhite,
  },
  shutterRecordDot: {
    width: 58,
    height: 58,
    borderRadius: 29,
    backgroundColor: colors.recordRed,
  },
  shutterStopSquare: {
    width: 28,
    height: 28,
    borderRadius: radii.xs,
    backgroundColor: colors.recordRed,
  },
  shutterCountdownCore: {
    width: 62,
    height: 62,
    borderRadius: 31,
    backgroundColor: colors.accent,
    alignItems: 'center',
    justifyContent: 'center',
  },
  shutterCountdownText: {
    ...typography.title,
    color: colors.textOnAccent,
    fontVariant: ['tabular-nums'],
  },
  pressed: {
    opacity: 0.8,
  },
});
