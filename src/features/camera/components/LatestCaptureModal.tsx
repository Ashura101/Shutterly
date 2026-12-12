import React from 'react';
import { Image, StyleSheet, Text, View } from 'react-native';
import {
  BottomSheetModal,
  colors,
  formatDurationMs,
  formatExposureEv,
  formatFileSize,
  formatShutterSpeedSec,
  radii,
  spacing,
  toFileUri,
  typography,
} from '../../../shared';
import type { LatestCaptureItem } from '../types';

export type LatestCaptureModalProps = {
  visible: boolean;
  capture: LatestCaptureItem | null;
  onClose: () => void;
};

/**
 * Latest capture preview & EXIF/DNG Capture Metadata Inspector modal.
 */
export function LatestCaptureModal({
  visible,
  capture,
  onClose,
}: LatestCaptureModalProps): React.JSX.Element {
  const title =
    capture?.kind === 'video'
      ? 'Video Metadata Inspector'
      : 'Capture Metadata Inspector';

  return (
    <BottomSheetModal
      visible={visible && capture != null}
      testID="latest-capture-modal"
      closeTestID="close-latest-capture-button"
      title={title}
      subtitle={capture?.result.displayName}
      onClose={onClose}>
      {capture && (
        <View testID="capture-metadata-inspector" style={styles.container}>
          {(capture.result.thumbnailUri ?? capture.result.mediaUri) != null && (
            <View style={styles.previewFrame}>
              <Image
                testID="latest-capture-modal-image"
                source={{
                  uri: toFileUri(
                    capture.result.thumbnailUri ?? capture.result.mediaUri,
                  ),
                }}
                style={styles.previewImage}
                resizeMode="contain"
              />
            </View>
          )}

          {capture.kind === 'photo' ? (
            <>
              <View testID="metadata-format-card" style={styles.metaCard}>
                <Text style={styles.sectionTitle}>Format & Resolution</Text>
                <MetaRow
                  label="Format"
                  value={formatCaptureFormatLabel(
                    capture.result.captureFormat,
                    capture.result.mimeType,
                  )}
                />
                <MetaRow
                  label="Resolution"
                  value={`${capture.result.width}×${capture.result.height}`}
                />
                <MetaRow
                  label="File Size"
                  value={formatFileSize(capture.result.fileSizeBytes)}
                />
                <MetaRow label="File" value={capture.result.displayName} />
                <MetaRow label="Folder" value={capture.result.relativePath} />
                {capture.result.captureGroupId != null && (
                  <MetaRow
                    label="Group ID"
                    value={capture.result.captureGroupId}
                  />
                )}
              </View>

              {capture.result.rawMediaUri != null && (
                <View testID="metadata-raw-pair-card" style={styles.metaCard}>
                  <Text style={styles.sectionTitle}>Paired RAW / DNG</Text>
                  <MetaRow
                    label="RAW File"
                    value={capture.result.rawDisplayName ?? 'Capture.dng'}
                  />
                  {capture.result.rawWidth != null &&
                    capture.result.rawHeight != null && (
                      <MetaRow
                        label="RAW Resolution"
                        value={`${capture.result.rawWidth}×${capture.result.rawHeight}`}
                      />
                    )}
                  {capture.result.rawFileSizeBytes != null && (
                    <MetaRow
                      label="RAW Size"
                      value={formatFileSize(capture.result.rawFileSizeBytes)}
                    />
                  )}
                  <MetaRow label="RAW URI" value={capture.result.rawMediaUri} />
                </View>
              )}

              <View testID="metadata-exif-card" style={styles.metaCard}>
                <Text style={styles.sectionTitle}>EXIF / DNG Optics & Exposure</Text>
                <MetaRow
                  label="Lens"
                  value={
                    capture.result.exif.lensModel ??
                    `Camera ${capture.result.cameraId} (${capture.result.lensFacing})`
                  }
                />
                <MetaRow
                  label="Camera ID"
                  value={`${capture.result.cameraId} (${capture.result.lensFacing})`}
                />
                <MetaRow
                  label="Focal Length"
                  value={
                    capture.result.exif.focalLengthMm != null
                      ? `${capture.result.exif.focalLengthMm.toFixed(2)} mm`
                      : 'n/a'
                  }
                />
                <MetaRow
                  label="Aperture"
                  value={
                    capture.result.exif.apertureFNumber != null
                      ? `f/${capture.result.exif.apertureFNumber.toFixed(1)}`
                      : 'n/a'
                  }
                />
                <MetaRow
                  label="ISO"
                  value={
                    capture.result.exif.iso != null
                      ? `${capture.result.exif.iso}`
                      : 'n/a'
                  }
                />
                <MetaRow
                  label="Shutter"
                  value={formatShutterSpeedSec(
                    capture.result.exif.exposureTimeSec,
                  )}
                />
                <MetaRow
                  label="EV"
                  value={
                    capture.isManualExposure
                      ? 'Manual'
                      : formatExposureEv(capture.capturedEv ?? 0)
                  }
                />
                <MetaRow
                  label="Aspect / Flash"
                  value={`${capture.result.aspectRatio} • ${capture.result.flashMode}`}
                />
                <MetaRow
                  label="Orientation"
                  value={`${capture.result.exif.orientation} (${capture.result.exif.rotationDegrees}°)`}
                />
                {capture.result.exif.dateTimeOriginal != null && (
                  <MetaRow
                    label="Captured At"
                    value={capture.result.exif.dateTimeOriginal}
                  />
                )}
                {(capture.result.exif.make != null ||
                  capture.result.exif.model != null) && (
                  <MetaRow
                    label="Device"
                    value={`${capture.result.exif.make ?? ''} ${capture.result.exif.model ?? ''}`.trim()}
                  />
                )}
                {capture.result.exif.software != null && (
                  <MetaRow
                    label="Software"
                    value={capture.result.exif.software}
                  />
                )}
                <MetaRow label="URI" value={capture.result.mediaUri} />
              </View>
            </>
          ) : (
            <View testID="metadata-video-card" style={styles.metaCard}>
              <Text style={styles.sectionTitle}>Video Metadata</Text>
              <MetaRow label="File" value={capture.result.displayName} />
              <MetaRow label="Folder" value={capture.result.relativePath} />
              <MetaRow
                label="Resolution"
                value={`${capture.result.width}×${capture.result.height}`}
              />
              <MetaRow
                label="Duration"
                value={formatDurationMs(capture.result.durationMs)}
              />
              <MetaRow
                label="File Size"
                value={formatFileSize(capture.result.fileSizeBytes)}
              />
              <MetaRow
                label="Camera"
                value={`${capture.result.cameraId} (${capture.result.lensFacing})`}
              />
              <MetaRow
                label="Audio"
                value={
                  capture.result.hasAudio
                    ? `${capture.result.activeAudioInputName ?? 'Microphone'} (${capture.result.activeAudioInputType ?? 'BUILTIN'})`
                    : capture.result.mutedFallback
                      ? 'Silent (microphone permission denied)'
                      : 'Muted'
                }
              />
              <MetaRow label="URI" value={capture.result.mediaUri} />
            </View>
          )}
        </View>
      )}
    </BottomSheetModal>
  );
}

function formatCaptureFormatLabel(
  captureFormat: string | undefined,
  mimeType: string | undefined,
): string {
  const fmt =
    captureFormat === 'JPEG_RAW'
      ? 'JPEG + RAW (DNG)'
      : captureFormat === 'RAW'
        ? 'RAW (DNG)'
        : captureFormat ?? 'JPEG';
  return mimeType ? `${fmt} (${mimeType})` : fmt;
}

function MetaRow({
  label,
  value,
}: {
  label: string;
  value: string;
}): React.JSX.Element {
  return (
    <View style={styles.row}>
      <Text style={styles.rowLabel}>{label}</Text>
      <View style={styles.rowValueWrap}>
        <Text style={styles.rowValue}>{value}</Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: spacing.md,
  },
  previewFrame: {
    height: 240,
    backgroundColor: colors.canvas,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
    overflow: 'hidden',
  },
  previewImage: {
    width: '100%',
    height: '100%',
  },
  metaCard: {
    backgroundColor: colors.surfaceMuted,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
    padding: spacing.md,
    gap: spacing.sm,
  },
  sectionTitle: {
    ...typography.subtitle,
    color: colors.accentBright,
  },
  row: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    gap: spacing.md,
  },
  rowLabel: {
    ...typography.label,
    color: colors.textSecondary,
  },
  rowValueWrap: {
    flexShrink: 1,
  },
  rowValue: {
    ...typography.body,
    fontSize: 13,
    color: colors.textPrimary,
    textAlign: 'right',
    fontVariant: ['tabular-nums'],
  },
});