import React from 'react';
import {
  Image,
  Modal,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import {
  CloseIcon,
  colors,
  formatDurationMs,
  formatFileSize,
  IconButton,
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

export function LatestCaptureModal({
  visible,
  capture,
  onClose,
}: LatestCaptureModalProps): React.JSX.Element {
  return (
    <Modal
      visible={visible && capture != null}
      animationType="slide"
      transparent
      onRequestClose={onClose}>
      <View testID="latest-capture-modal" style={styles.backdrop}>
        <View style={styles.sheet}>
          <View style={styles.header}>
            <Text style={styles.title}>
              {capture?.kind === 'video' ? 'Latest Video' : 'Latest Photo'}
            </Text>
            <IconButton
              testID="close-latest-capture-button"
              size="sm"
              accessibilityLabel="Close capture preview"
              icon={<CloseIcon />}
              onPress={onClose}
            />
          </View>

          {capture && (
            <ScrollView contentContainerStyle={styles.body}>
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

              <View style={styles.metaCard}>
                <MetaRow label="File" value={capture.result.displayName} />
                <MetaRow label="Folder" value={capture.result.relativePath} />
                <MetaRow
                  label="Resolution"
                  value={`${capture.result.width}×${capture.result.height}`}
                />
                <MetaRow
                  label="Size"
                  value={formatFileSize(capture.result.fileSizeBytes)}
                />
                <MetaRow
                  label="Camera"
                  value={`${capture.result.cameraId} (${capture.result.lensFacing})`}
                />

                {capture.kind === 'photo' ? (
                  <>
                    <MetaRow
                      label="Aspect / Flash"
                      value={`${capture.result.aspectRatio} • ${capture.result.flashMode}`}
                    />
                    <MetaRow
                      label="EXIF Orientation"
                      value={`${capture.result.exif.orientation} (${capture.result.exif.rotationDegrees}°)`}
                    />
                    {(capture.result.exif.focalLengthMm != null ||
                      capture.result.exif.apertureFNumber != null) && (
                      <MetaRow
                        label="Optics"
                        value={`${capture.result.exif.focalLengthMm ?? 'n/a'}mm • f/${capture.result.exif.apertureFNumber ?? 'n/a'}`}
                      />
                    )}
                    {(capture.result.exif.iso != null ||
                      capture.result.exif.exposureTimeSec != null) && (
                      <MetaRow
                        label="Exposure"
                        value={`ISO ${capture.result.exif.iso ?? 'n/a'} • ${capture.result.exif.exposureTimeSec != null ? `${capture.result.exif.exposureTimeSec}s` : 'n/a'}`}
                      />
                    )}
                  </>
                ) : (
                  <>
                    <MetaRow
                      label="Duration"
                      value={formatDurationMs(capture.result.durationMs)}
                    />
                    <MetaRow
                      label="Audio"
                      value={
                        capture.result.hasAudio
                          ? 'Recorded with microphone'
                          : capture.result.mutedFallback
                            ? 'Silent (microphone permission denied)'
                            : 'Muted'
                      }
                    />
                  </>
                )}
                <MetaRow label="URI" value={capture.result.mediaUri} />
              </View>
            </ScrollView>
          )}
        </View>
      </View>
    </Modal>
  );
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
      <Pressable style={styles.rowValueWrap}>
        <Text style={styles.rowValue}>{value}</Text>
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: colors.scrimStrong,
    justifyContent: 'flex-end',
  },
  sheet: {
    maxHeight: '88%',
    backgroundColor: colors.surface,
    borderTopLeftRadius: radii.lg,
    borderTopRightRadius: radii.lg,
    borderTopWidth: 1,
    borderColor: colors.borderSubtle,
    padding: spacing.lg,
    gap: spacing.md,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  title: {
    ...typography.title,
    color: colors.textPrimary,
  },
  body: {
    gap: spacing.md,
    paddingBottom: spacing.lg,
  },
  previewFrame: {
    height: 260,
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
  },
});
