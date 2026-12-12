import React, { useCallback, useEffect, useState } from 'react';
import {
  Image,
  Modal,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import {
  captureSmokePhoto,
  getCameraCapabilities,
  getRuntimeDiagnostics,
  isNativeCameraAvailable,
  isNativeDiagnosticsAvailable,
  type CameraAspectRatio,
  type CameraCapabilityMatrix,
  type CameraDeviceCapability,
  type CameraFlashMode,
  type CameraLensFacing,
  type CameraTimerSeconds,
  type RuntimeDiagnostics,
  type SmokeCaptureResult,
} from '../../../native';
import {
  CloseIcon,
  colors,
  formatFileSize,
  IconButton,
  PillControl,
  radii,
  spacing,
  toFileUri,
  typography,
} from '../../../shared';
import type { ActiveCameraCapabilities, PermissionStatus } from '../types';

export type DiagnosticsSettingsModalProps = {
  visible: boolean;
  onClose: () => void;
  activeCapabilities: ActiveCameraCapabilities;
  capabilityMatrix: CameraCapabilityMatrix | null;
  lensFacing: CameraLensFacing;
  aspectRatio: CameraAspectRatio;
  timerSeconds: CameraTimerSeconds;
  flashMode: CameraFlashMode;
  gridEnabled: boolean;
  levelEnabled: boolean;
  zoomRatio: number;
  isPreviewActive: boolean;
  cameraPermission: PermissionStatus;
  audioPermission: PermissionStatus;
};

type DiagnosticsLoadState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'unavailable'; message: string }
  | { status: 'error'; message: string }
  | { status: 'ready'; data: RuntimeDiagnostics };

type MatrixLoadState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'unavailable'; message: string }
  | { status: 'error'; message: string }
  | { status: 'ready'; data: CameraCapabilityMatrix };

type SmokeCaptureState =
  | { status: 'idle' }
  | { status: 'capturing' }
  | { status: 'error'; message: string }
  | { status: 'ready'; data: SmokeCaptureResult };

export function DiagnosticsSettingsModal({
  visible,
  onClose,
  activeCapabilities,
  capabilityMatrix,
  lensFacing,
  aspectRatio,
  timerSeconds,
  flashMode,
  gridEnabled,
  levelEnabled,
  zoomRatio,
  isPreviewActive,
  cameraPermission,
  audioPermission,
}: DiagnosticsSettingsModalProps): React.JSX.Element {
  const [diagnostics, setDiagnostics] = useState<DiagnosticsLoadState>({
    status: 'idle',
  });
  const [matrixState, setMatrixState] = useState<MatrixLoadState>({
    status: 'idle',
  });
  const [smokeState, setSmokeState] = useState<SmokeCaptureState>({
    status: 'idle',
  });

  const runPing = useCallback(async () => {
    if (!isNativeDiagnosticsAvailable()) {
      setDiagnostics({
        status: 'unavailable',
        message: 'NativeDiagnostics TurboModule unavailable in current runtime.',
      });
      return;
    }
    setDiagnostics({ status: 'loading' });
    try {
      const data = await getRuntimeDiagnostics('shutterly-ping');
      setDiagnostics({ status: 'ready', data });
    } catch (err) {
      setDiagnostics({
        status: 'error',
        message: err instanceof Error ? err.message : 'Diagnostics ping failed',
      });
    }
  }, []);

  const runCameraInspection = useCallback(async () => {
    if (!isNativeCameraAvailable()) {
      setMatrixState({
        status: 'unavailable',
        message: 'NativeCamera TurboModule unavailable in current runtime.',
      });
      return;
    }
    setMatrixState({ status: 'loading' });
    try {
      const data = await getCameraCapabilities();
      setMatrixState({ status: 'ready', data });
    } catch (err) {
      setMatrixState({
        status: 'error',
        message:
          err instanceof Error ? err.message : 'Camera inspection failed',
      });
    }
  }, []);

  const runSmokeCapture = useCallback(async () => {
    if (!isNativeCameraAvailable()) {
      setSmokeState({
        status: 'error',
        message: 'NativeCamera TurboModule unavailable.',
      });
      return;
    }
    setSmokeState({ status: 'capturing' });
    try {
      const data = await captureSmokePhoto();
      setSmokeState({ status: 'ready', data });
    } catch (err) {
      setSmokeState({
        status: 'error',
        message: err instanceof Error ? err.message : 'Smoke capture failed',
      });
    }
  }, []);

  useEffect(() => {
    if (!visible) {
      return;
    }
    runPing();
    if (capabilityMatrix) {
      setMatrixState({ status: 'ready', data: capabilityMatrix });
    } else {
      runCameraInspection();
    }
  }, [capabilityMatrix, runCameraInspection, runPing, visible]);

  return (
    <Modal
      visible={visible}
      animationType="slide"
      transparent
      onRequestClose={onClose}>
      <View testID="diagnostics-settings-modal" style={styles.backdrop}>
        <View style={styles.sheet}>
          <View style={styles.header}>
            <View>
              <Text style={styles.title}>Camera Settings & Diagnostics</Text>
              <Text style={styles.subtitle}>
                Active capabilities, persisted preferences & M0 hardware matrix
              </Text>
            </View>
            <IconButton
              testID="close-diagnostics-button"
              size="sm"
              accessibilityLabel="Close settings and diagnostics"
              icon={<CloseIcon />}
              onPress={onClose}
            />
          </View>

          <ScrollView contentContainerStyle={styles.scrollContent}>
            {/* Active Session & Preferences */}
            <View style={styles.card}>
              <Text style={styles.cardTitle}>Active Camera & Preferences</Text>
              <InfoRow
                label="Active Lens"
                value={`Camera ${activeCapabilities.cameraId} (${lensFacing})`}
              />
              <InfoRow
                label="Zoom / Range"
                value={`${zoomRatio.toFixed(1)}× (${activeCapabilities.zoomRange.min.toFixed(1)}×–${activeCapabilities.zoomRange.max.toFixed(1)}×)`}
              />
              <InfoRow
                label="Focus Mode"
                value={
                  activeCapabilities.isFixedFocus
                    ? 'Fixed-Focus (AE Metering)'
                    : activeCapabilities.supportsAutoFocus
                      ? 'Auto-Focus + Tap Metering'
                      : 'Unavailable'
                }
              />
              <InfoRow
                label="EV Range"
                value={
                  activeCapabilities.supportsExposureCompensation
                    ? `${activeCapabilities.evRange.min}..${activeCapabilities.evRange.max} (${activeCapabilities.evStep} EV step)`
                    : 'Unsupported'
                }
              />
              <InfoRow
                label="Flash / Torch"
                value={
                  activeCapabilities.hasFlashUnit
                    ? `${flashMode} (Hardware Ready)`
                    : 'No Flash Unit'
                }
              />
              <InfoRow
                label="Aspect / Timer"
                value={`${aspectRatio} • ${timerSeconds === 0 ? 'Timer Off' : `${timerSeconds}s`}`}
              />
              <InfoRow
                label="Overlays"
                value={`Grid: ${gridEnabled ? 'On' : 'Off'} • Level: ${levelEnabled ? 'On' : 'Off'}`}
              />
              <InfoRow
                label="Permissions"
                value={`Camera: ${cameraPermission} • Mic: ${audioPermission}`}
              />
              <InfoRow
                label="Media Storage"
                value="Pictures/Shutterly • Movies/Shutterly"
              />
            </View>

            {/* Smoke JPEG Quick Test */}
            <View style={styles.card}>
              <View style={styles.cardHeader}>
                <Text style={styles.cardTitle}>M0 Smoke JPEG Test</Text>
                <PillControl
                  testID="smoke-capture-button"
                  compact
                  tone="accent"
                  disabled={!isPreviewActive || smokeState.status === 'capturing'}
                  label={
                    smokeState.status === 'capturing'
                      ? 'Capturing...'
                      : 'Smoke JPEG'
                  }
                  onPress={runSmokeCapture}
                />
              </View>
              {!isPreviewActive && (
                <Text style={styles.metaText}>
                  Start camera preview to run smoke JPEG capture.
                </Text>
              )}
              {smokeState.status === 'error' && (
                <Text style={styles.errorText}>{smokeState.message}</Text>
              )}
              {smokeState.status === 'ready' && (
                <View testID="smoke-capture-output" style={styles.subCard}>
                  <View style={styles.smokeImageFrame}>
                    <Image
                      testID="smoke-capture-preview"
                      source={{ uri: toFileUri(smokeState.data.filePath) }}
                      style={styles.smokeImage}
                      resizeMode="contain"
                    />
                  </View>
                  <InfoRow
                    label="Camera / Size"
                    value={`ID ${smokeState.data.cameraId} • ${smokeState.data.width}×${smokeState.data.height} (${formatFileSize(smokeState.data.fileSizeBytes)})`}
                  />
                  <InfoRow
                    label="Duration"
                    value={`${smokeState.data.captureDurationMs} ms`}
                  />
                </View>
              )}
            </View>

            {/* NativeDiagnostics Ping */}
            <View style={styles.card}>
              <View style={styles.cardHeader}>
                <Text style={styles.cardTitle}>NativeDiagnostics Ping</Text>
                <PillControl
                  testID="ping-button"
                  compact
                  label="Re-Ping"
                  onPress={runPing}
                />
              </View>
              {diagnostics.status === 'loading' && (
                <Text style={styles.metaText}>Querying NativeDiagnostics...</Text>
              )}
              {diagnostics.status === 'unavailable' && (
                <Text style={styles.warningText}>{diagnostics.message}</Text>
              )}
              {diagnostics.status === 'error' && (
                <Text style={styles.errorText}>{diagnostics.message}</Text>
              )}
              {diagnostics.status === 'ready' && (
                <View testID="diagnostics-output" style={styles.rows}>
                  <InfoRow label="Platform" value={diagnostics.data.platform} />
                  <InfoRow
                    label="Device"
                    value={`${diagnostics.data.manufacturer} ${diagnostics.data.model}`}
                  />
                  <InfoRow
                    label="Android SDK"
                    value={`${diagnostics.data.sdkInt} (${diagnostics.data.osRelease})`}
                  />
                  <InfoRow
                    label="New Arch"
                    value={String(diagnostics.data.newArchEnabled)}
                  />
                  <InfoRow
                    label="App"
                    value={`${diagnostics.data.appVersion} (${diagnostics.data.buildType})`}
                  />
                </View>
              )}
            </View>

            {/* Camera Capability Matrix */}
            <View style={styles.card}>
              <View style={styles.cardHeader}>
                <Text style={styles.cardTitle}>Camera Capability Matrix</Text>
                <PillControl
                  testID="inspect-cameras-button"
                  compact
                  label="Re-Scan"
                  onPress={runCameraInspection}
                />
              </View>
              {matrixState.status === 'loading' && (
                <Text style={styles.metaText}>
                  Enumerating Camera2 + CameraX...
                </Text>
              )}
              {matrixState.status === 'unavailable' && (
                <Text style={styles.warningText}>{matrixState.message}</Text>
              )}
              {matrixState.status === 'error' && (
                <Text style={styles.errorText}>{matrixState.message}</Text>
              )}
              {matrixState.status === 'ready' && (
                <View testID="camera-matrix-output" style={styles.rows}>
                  <InfoRow
                    label="Enumerated"
                    value={`${matrixState.data.logicalCameraIdCount} listed / ${matrixState.data.totalEnumeratedCameraCount} total`}
                  />
                  <InfoRow
                    label="CameraX / Ext"
                    value={`${matrixState.data.cameraXAvailable} / ${matrixState.data.cameraXExtensionsAvailable}`}
                  />
                  {matrixState.data.cameras.map(cam => (
                    <DeviceCapabilityCard key={cam.cameraId} camera={cam} />
                  ))}
                </View>
              )}
            </View>
          </ScrollView>
        </View>
      </View>
    </Modal>
  );
}

function DeviceCapabilityCard({
  camera,
}: {
  camera: CameraDeviceCapability;
}): React.JSX.Element {
  const jpegStream = camera.streamCapabilities.find(
    s => s.formatName === 'JPEG',
  );
  return (
    <View style={styles.subCard}>
      <Text style={styles.subCardTitle}>
        Camera {camera.cameraId} ({camera.lensFacing} • {camera.hardwareLevel})
        {camera.isPhysicalOnly ? ' [Physical]' : ''}
      </Text>
      <InfoRow
        label="Focal / Aperture"
        value={`${camera.focalLengthsMm.join(', ') || 'n/a'}mm | f/${camera.aperturesFNumber.join(', ') || 'n/a'}`}
      />
      <InfoRow
        label="Max JPEG"
        value={
          jpegStream?.maxResolution
            ? `${jpegStream.maxResolution.width}×${jpegStream.maxResolution.height} (${jpegStream.maxResolution.megapixels}MP)`
            : 'n/a'
        }
      />
      <InfoRow
        label="RAW / Manual"
        value={`${camera.supportsRaw} / ${camera.supportsManualSensor}`}
      />
    </View>
  );
}

function InfoRow({
  label,
  value,
}: {
  label: string;
  value: string;
}): React.JSX.Element {
  return (
    <View style={styles.row}>
      <Text style={styles.rowLabel}>{label}</Text>
      <Text style={styles.rowValue}>{value}</Text>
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
    height: '88%',
    backgroundColor: colors.canvas,
    borderTopLeftRadius: radii.lg,
    borderTopRightRadius: radii.lg,
    borderTopWidth: 1,
    borderColor: colors.borderSubtle,
    paddingHorizontal: spacing.lg,
    paddingTop: spacing.lg,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: spacing.md,
    gap: spacing.md,
  },
  title: {
    ...typography.title,
    color: colors.textPrimary,
  },
  subtitle: {
    ...typography.caption,
    color: colors.textSecondary,
    marginTop: 2,
  },
  scrollContent: {
    gap: spacing.md,
    paddingBottom: spacing.xxl,
  },
  card: {
    backgroundColor: colors.surface,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
    padding: spacing.md,
    gap: spacing.sm,
  },
  cardHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
  },
  cardTitle: {
    ...typography.subtitle,
    color: colors.textPrimary,
  },
  subCard: {
    backgroundColor: colors.surfaceMuted,
    borderRadius: radii.sm,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
    padding: spacing.sm,
    gap: spacing.xs,
  },
  subCardTitle: {
    ...typography.label,
    color: colors.accentBright,
  },
  smokeImageFrame: {
    height: 160,
    backgroundColor: colors.canvas,
    borderRadius: radii.xs,
    overflow: 'hidden',
  },
  smokeImage: {
    width: '100%',
    height: '100%',
  },
  rows: {
    gap: spacing.xs,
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
  rowValue: {
    ...typography.body,
    fontSize: 12,
    color: colors.textPrimary,
    flexShrink: 1,
    textAlign: 'right',
  },
  metaText: {
    ...typography.body,
    fontSize: 13,
    color: colors.textSecondary,
  },
  warningText: {
    ...typography.body,
    fontSize: 13,
    color: colors.warning,
  },
  errorText: {
    ...typography.body,
    fontSize: 13,
    color: colors.danger,
  },
});
