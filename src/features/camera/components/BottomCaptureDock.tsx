import React from 'react';
import { Image, Pressable, StyleSheet, Text, View } from 'react-native';
import type {
  BurstCaptureStatus,
  CameraTimerSeconds,
  StillCaptureFormat,
  VideoRecordingStatus,
} from '../../../native';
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
  timerSeconds: CameraTimerSeconds;
  supportsBurstCapture: boolean;
  stillFormat: StillCaptureFormat;
  burstStatus: BurstCaptureStatus;
  recordingStatus: VideoRecordingStatus;
  latestCapture: LatestCaptureItem | null;
  orientationDegrees: number;
  onSelectPreset: (preset: LensPresetOption) => void;
  onSelectMode: (mode: CameraCaptureMode) => void;
  onPressCapture: () => void;
  onStartBurst: () => void;
  onStopBurst: () => void;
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
  timerSeconds,
  supportsBurstCapture,
  stillFormat,
  burstStatus,
  recordingStatus,
  latestCapture,
  orientationDegrees,
  onSelectPreset,
  onSelectMode,
  onPressCapture,
  onStartBurst,
  onStopBurst,
  onTogglePauseResume,
  onFlipCamera,
  onOpenLatestCapture,
}: BottomCaptureDockProps): React.JSX.Element {
  const isRecording = recordingStatus.isRecording;
  const isBurstActive = burstStatus.isActive;
  const isCountdownActive = countdownRemaining != null;
  const disableModeSwitch =
    isRecording || isCapturing || isBurstActive || isCountdownActive;
  const disableFlip =
    isRecording || isCapturing || isBurstActive || isCountdownActive;
  const disableCapture =
    !isPreviewActive ||
    (captureMode !== 'VIDEO' && isCapturing && !isBurstActive);

  const canLongPressBurst =
    captureMode !== 'VIDEO' &&
    supportsBurstCapture &&
    timerSeconds === 0 &&
    isPreviewActive &&
    !isCapturing &&
    !isCountdownActive;

  const thumbnailUri =
    latestCapture?.result.thumbnailUri ?? latestCapture?.result.mediaUri;

  return (
    <View
      pointerEvents="box-none"
      style={[
        styles.wrapper,
        { paddingBottom: Math.max(bottomInset, spacing.md) + spacing.sm },
      ]}>
      {/* Live Burst Progress Banner */}
      {isBurstActive && (
        <View testID="burst-progress-pill" style={styles.burstBanner}>
          <Text testID="burst-frame-count-badge" style={styles.burstBannerText}>
            {`BURST ${burstStatus.framesCaptured}/${burstStatus.maxFrames} • Saved ${burstStatus.framesSaved}`}
          </Text>
        </View>
      )}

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
              disabled={isCapturing || isBurstActive || isCountdownActive}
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
        {captureMode !== 'VIDEO' && stillFormat !== 'JPEG' && (
          <View testID="active-format-badge" style={styles.formatPill}>
            <Text style={styles.formatPillText}>
              {stillFormat === 'JPEG_RAW' ? 'JPG+RAW' : stillFormat}
            </Text>
          </View>
        )}
      </View>

      {/* Photo / Pro / Video Mode Toggle */}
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
          testID="mode-pro-button"
          compact
          selected={captureMode === 'PRO'}
          disabled={disableModeSwitch}
          tone={captureMode === 'PRO' ? 'accent' : 'default'}
          label="PRO"
          onPress={() => {
            onSelectMode('PRO');
          }}
          accessibilityLabel="Pro manual mode"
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
                    {latestCapture?.kind === 'photo' &&
                      latestCapture.result.captureFormat != null &&
                      latestCapture.result.captureFormat !== 'JPEG' && (
                        <View style={styles.videoBadge}>
                          <Text style={styles.videoBadgeText}>
                            {latestCapture.result.captureFormat === 'JPEG_RAW'
                              ? 'J+R'
                              : latestCapture.result.captureFormat}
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

        {/* Center Slot: Shutter / Burst / Record / Stop Button */}
        <Pressable
          testID="shutter-button"
          disabled={disableCapture}
          onPress={() => {
            if (isBurstActive) {
              onStopBurst();
              return;
            }
            onPressCapture();
          }}
          onLongPress={canLongPressBurst ? onStartBurst : undefined}
          onPressOut={() => {
            if (isBurstActive) {
              onStopBurst();
            }
          }}
          delayLongPress={280}
          accessibilityRole="button"
          accessibilityLabel={
            isBurstActive
              ? `Burst capturing ${burstStatus.framesCaptured} frames`
              : isCountdownActive
                ? 'Cancel shutter timer'
                : captureMode === 'VIDEO'
                  ? isRecording
                    ? 'Stop video recording'
                    : 'Start video recording'
                  : 'Capture photo or hold for burst'
          }
          accessibilityState={{ disabled: disableCapture }}
          style={({ pressed }) => [
            styles.shutterOuter,
            isBurstActive && styles.shutterBurstOuter,
            disableCapture && styles.shutterDisabled,
            pressed && !disableCapture && styles.shutterPressed,
          ]}>
          {isBurstActive ? (
            <View testID="shutter-burst-core" style={styles.shutterBurstCore}>
              <Text style={styles.shutterBurstText}>
                {burstStatus.framesCaptured}
              </Text>
            </View>
          ) : isCountdownActive ? (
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
            <View
              testID="shutter-photo-core"
              style={[
                styles.shutterPhotoCore,
                captureMode === 'PRO' && styles.shutterProRing,
              ]}
            />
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
  burstBanner: {
    alignSelf: 'center',
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.accent,
    paddingHorizontal: spacing.md,
    paddingVertical: 3,
  },
  burstBannerText: {
    ...typography.monoChip,
    color: colors.accentBright,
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
  formatPill: {
    backgroundColor: colors.glassActive,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.accent,
    paddingHorizontal: spacing.sm,
    paddingVertical: 3,
  },
  formatPillText: {
    ...typography.caption,
    fontSize: 10,
    color: colors.accentBright,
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
  shutterBurstOuter: {
    borderColor: colors.accentBright,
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
  shutterProRing: {
    borderWidth: 2,
    borderColor: colors.accent,
  },
  shutterBurstCore: {
    width: 62,
    height: 62,
    borderRadius: 31,
    backgroundColor: colors.accent,
    alignItems: 'center',
    justifyContent: 'center',
  },
  shutterBurstText: {
    ...typography.title,
    color: colors.textOnAccent,
    fontVariant: ['tabular-nums'],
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