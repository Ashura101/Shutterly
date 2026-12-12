import React, { useCallback, useEffect, useState } from 'react';
import {
  Image,
  PermissionsAndroid,
  Platform,
  Pressable,
  ScrollView,
  StatusBar,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import {
  SafeAreaProvider,
  useSafeAreaInsets,
} from 'react-native-safe-area-context';
import {
  CameraPreviewContainer,
  captureSmokePhoto,
  getCameraCapabilities,
  getRuntimeDiagnostics,
  isNativeCameraAvailable,
  isNativeDiagnosticsAvailable,
  startCameraPreview,
  stopCameraPreview,
  type CameraCapabilityMatrix,
  type CameraDeviceCapability,
  type CameraLensFacing,
  type CameraPreviewStatus,
  type RuntimeDiagnostics,
  type SmokeCaptureResult,
} from './src/native';

type DiagnosticsState =
  | { status: 'loading' }
  | { status: 'unavailable'; message: string }
  | { status: 'error'; message: string }
  | { status: 'ready'; data: RuntimeDiagnostics };

type CameraMatrixState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'unavailable'; message: string }
  | { status: 'error'; message: string }
  | { status: 'ready'; data: CameraCapabilityMatrix };

type CaptureState =
  | { status: 'idle' }
  | { status: 'capturing' }
  | { status: 'error'; message: string }
  | { status: 'ready'; data: SmokeCaptureResult };

function App(): React.JSX.Element {
  return (
    <SafeAreaProvider>
      <StatusBar barStyle="light-content" />
      <FoundationSmokeScreen />
    </SafeAreaProvider>
  );
}

function FoundationSmokeScreen(): React.JSX.Element {
  const safeAreaInsets = useSafeAreaInsets();
  const [diagnostics, setDiagnostics] = useState<DiagnosticsState>({
    status: 'loading',
  });
  const [cameraMatrix, setCameraMatrix] = useState<CameraMatrixState>({
    status: 'idle',
  });
  const [previewStatus, setPreviewStatus] = useState<CameraPreviewStatus>({
    isPreviewActive: false,
    hasAttachedSurface: false,
    hasBoundImageCapture: false,
  });
  const [lensFacing, setLensFacing] = useState<CameraLensFacing>('BACK');
  const [previewError, setPreviewError] = useState<string | null>(null);
  const [captureState, setCaptureState] = useState<CaptureState>({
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
      const message =
        err instanceof Error ? err.message : 'Unknown diagnostics error';
      setDiagnostics({ status: 'error', message });
    }
  }, []);

  const runCameraInspection = useCallback(async () => {
    if (!isNativeCameraAvailable()) {
      setCameraMatrix({
        status: 'unavailable',
        message: 'NativeCamera TurboModule unavailable in current runtime.',
      });
      return;
    }

    setCameraMatrix({ status: 'loading' });
    try {
      const data = await getCameraCapabilities();
      setCameraMatrix({ status: 'ready', data });
    } catch (err) {
      const message =
        err instanceof Error ? err.message : 'Camera inspection failed';
      setCameraMatrix({ status: 'error', message });
    }
  }, []);

  const handleTogglePreview = useCallback(async () => {
    if (!isNativeCameraAvailable()) {
      setPreviewError('NativeCamera TurboModule unavailable.');
      return;
    }

    setPreviewError(null);
    if (previewStatus.isPreviewActive) {
      try {
        const nextStatus = await stopCameraPreview();
        setPreviewStatus(nextStatus);
      } catch (err) {
        setPreviewError(
          err instanceof Error ? err.message : 'Failed to stop preview',
        );
      }
      return;
    }

    try {
      const granted = await ensureCameraPermission();
      if (!granted) {
        setPreviewError('Camera permission denied.');
        return;
      }
      const nextStatus = await startCameraPreview({ lensFacing });
      setPreviewStatus(nextStatus);
    } catch (err) {
      setPreviewError(
        err instanceof Error ? err.message : 'Failed to start preview',
      );
    }
  }, [lensFacing, previewStatus.isPreviewActive]);

  const handleSwitchLens = useCallback(async () => {
    const nextFacing: CameraLensFacing =
      lensFacing === 'BACK' ? 'FRONT' : 'BACK';
    setLensFacing(nextFacing);

    if (previewStatus.isPreviewActive && isNativeCameraAvailable()) {
      setPreviewError(null);
      try {
        const nextStatus = await startCameraPreview({ lensFacing: nextFacing });
        setPreviewStatus(nextStatus);
      } catch (err) {
        setPreviewError(
          err instanceof Error ? err.message : 'Failed to switch lens',
        );
      }
    }
  }, [lensFacing, previewStatus.isPreviewActive]);

  const handleSmokeCapture = useCallback(async () => {
    if (!isNativeCameraAvailable()) {
      setCaptureState({
        status: 'error',
        message: 'NativeCamera TurboModule unavailable.',
      });
      return;
    }

    setCaptureState({ status: 'capturing' });
    try {
      const result = await captureSmokePhoto();
      setCaptureState({ status: 'ready', data: result });
    } catch (err) {
      setCaptureState({
        status: 'error',
        message: err instanceof Error ? err.message : 'Smoke capture failed',
      });
    }
  }, []);

  useEffect(() => {
    runPing();
    runCameraInspection();
  }, [runPing, runCameraInspection]);

  const previewOverlay = previewStatus.isPreviewActive
    ? undefined
    : 'Fabric Preview Container Ready (Standby)';

  return (
    <ScrollView
      style={styles.root}
      contentContainerStyle={[
        styles.content,
        {
          paddingTop: safeAreaInsets.top + 16,
          paddingBottom: safeAreaInsets.bottom + 24,
        },
      ]}>
      <Text style={styles.title}>Shutterly Foundation</Text>
      <Text style={styles.subtitle}>
        New Architecture TurboModule + Fabric + S25 Camera Diagnostics
      </Text>

      <View style={styles.previewFrame}>
        <CameraPreviewContainer
          testID="fabric-preview-container"
          style={styles.previewContainer}
          overlayLabel={previewOverlay}
          isActive={previewStatus.isPreviewActive}
          resizeMode="cover"
          implementationMode="compatible"
        />
      </View>

      <View style={styles.actionRow}>
        <Pressable
          testID="preview-toggle-button"
          onPress={() => {
            handleTogglePreview();
          }}
          style={[
            styles.button,
            previewStatus.isPreviewActive && styles.buttonDanger,
          ]}>
          <Text style={styles.buttonText}>
            {previewStatus.isPreviewActive ? 'Stop Preview' : 'Start Preview'}
          </Text>
        </Pressable>

        <Pressable
          testID="lens-toggle-button"
          onPress={() => {
            handleSwitchLens();
          }}
          style={styles.buttonSecondary}>
          <Text style={styles.buttonText}>Lens: {lensFacing}</Text>
        </Pressable>

        <Pressable
          testID="smoke-capture-button"
          onPress={() => {
            handleSmokeCapture();
          }}
          style={[
            styles.button,
            !previewStatus.isPreviewActive && styles.buttonDisabled,
          ]}>
          <Text style={styles.buttonText}>Smoke JPEG</Text>
        </Pressable>
      </View>

      {previewError != null && (
        <Text style={styles.errorText}>{previewError}</Text>
      )}

      {captureState.status === 'capturing' && (
        <Text style={styles.metaText}>Capturing smoke JPEG...</Text>
      )}
      {captureState.status === 'error' && (
        <Text style={styles.errorText}>{captureState.message}</Text>
      )}
      {captureState.status === 'ready' && (
        <View testID="smoke-capture-output" style={styles.card}>
          <View style={styles.cardHeader}>
            <Text style={styles.cardTitle}>Smoke JPEG Capture</Text>
            <Pressable
              testID="clear-smoke-capture-button"
              onPress={() => {
                setCaptureState({ status: 'idle' });
              }}
              style={styles.buttonSecondary}>
              <Text style={styles.buttonText}>Clear</Text>
            </Pressable>
          </View>
          <View style={styles.capturedImageFrame}>
            <Image
              testID="smoke-capture-preview"
              source={{ uri: toFileUri(captureState.data.filePath) }}
              style={styles.capturedImage}
              resizeMode="contain"
            />
          </View>
          <DiagnosticRow
            label="Camera ID"
            value={captureState.data.cameraId}
          />
          <DiagnosticRow
            label="Resolution"
            value={`${captureState.data.width}x${captureState.data.height}`}
          />
          <DiagnosticRow
            label="Size"
            value={`${(captureState.data.fileSizeBytes / 1024).toFixed(1)} KB`}
          />
          <DiagnosticRow
            label="Duration"
            value={`${captureState.data.captureDurationMs} ms`}
          />
          <DiagnosticRow label="Path" value={captureState.data.filePath} />
        </View>
      )}

      <View style={styles.card}>
        <View style={styles.cardHeader}>
          <Text style={styles.cardTitle}>NativeDiagnostics Ping</Text>
          <Pressable
            testID="ping-button"
            onPress={() => {
              runPing();
            }}
            style={styles.button}>
            <Text style={styles.buttonText}>Re-Ping</Text>
          </Pressable>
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
            <DiagnosticRow label="Platform" value={diagnostics.data.platform} />
            <DiagnosticRow
              label="Device"
              value={`${diagnostics.data.manufacturer} ${diagnostics.data.model}`}
            />
            <DiagnosticRow
              label="Android SDK"
              value={`${diagnostics.data.sdkInt} (${diagnostics.data.osRelease})`}
            />
            <DiagnosticRow
              label="ABIs"
              value={diagnostics.data.supportedAbis.join(', ')}
            />
            <DiagnosticRow
              label="App"
              value={`${diagnostics.data.appVersion} (${diagnostics.data.buildType})`}
            />
            <DiagnosticRow
              label="New Arch"
              value={String(diagnostics.data.newArchEnabled)}
            />
            <DiagnosticRow
              label="Echo"
              value={diagnostics.data.echo ?? 'none'}
            />
          </View>
        )}
      </View>

      <View style={styles.card}>
        <View style={styles.cardHeader}>
          <Text style={styles.cardTitle}>Camera Capability Matrix</Text>
          <Pressable
            testID="inspect-cameras-button"
            onPress={() => {
              runCameraInspection();
            }}
            style={styles.button}>
            <Text style={styles.buttonText}>Re-Scan</Text>
          </Pressable>
        </View>

        {cameraMatrix.status === 'loading' && (
          <Text style={styles.metaText}>Enumerating Camera2 + CameraX...</Text>
        )}
        {cameraMatrix.status === 'unavailable' && (
          <Text style={styles.warningText}>{cameraMatrix.message}</Text>
        )}
        {cameraMatrix.status === 'error' && (
          <Text style={styles.errorText}>{cameraMatrix.message}</Text>
        )}
        {cameraMatrix.status === 'ready' && (
          <View testID="camera-matrix-output" style={styles.rows}>
            <DiagnosticRow
              label="Enumerated Cameras"
              value={`${cameraMatrix.data.logicalCameraIdCount} listed / ${cameraMatrix.data.totalEnumeratedCameraCount} total`}
            />
            <DiagnosticRow
              label="CameraX / Extensions"
              value={`${cameraMatrix.data.cameraXAvailable} / ${cameraMatrix.data.cameraXExtensionsAvailable}`}
            />
            {cameraMatrix.data.cameraXError != null && (
              <Text style={styles.warningText}>
                {cameraMatrix.data.cameraXError}
              </Text>
            )}
            {cameraMatrix.data.cameras.map(cam => (
              <CameraDeviceCard key={cam.cameraId} camera={cam} />
            ))}
          </View>
        )}
      </View>
    </ScrollView>
  );
}

function CameraDeviceCard({
  camera,
}: {
  camera: CameraDeviceCapability;
}): React.JSX.Element {
  const jpegStream = camera.streamCapabilities.find(
    s => s.formatName === 'JPEG',
  );
  const rawStream = camera.streamCapabilities.find(
    s => s.formatName === 'RAW_SENSOR',
  );
  const supportedExts = camera.cameraXExtensions
    .filter(e => e.supported)
    .map(e => e.mode);

  return (
    <View style={styles.subCard}>
      <Text style={styles.subCardTitle}>
        Camera {camera.cameraId} ({camera.lensFacing} • {camera.hardwareLevel})
        {camera.isPhysicalOnly ? ' [Physical Only]' : ''}
      </Text>
      <DiagnosticRow
        label="Focal / Aperture"
        value={`${camera.focalLengthsMm.join(', ') || 'n/a'}mm | f/${camera.aperturesFNumber.join(', ') || 'n/a'}`}
      />
      <DiagnosticRow
        label="RAW / Manual / 10-bit"
        value={`${camera.supportsRaw} / ${camera.supportsManualSensor} / ${camera.supportsTenBitDynamicRange}`}
      />
      <DiagnosticRow
        label="ISO / Shutter"
        value={`${formatRange(camera.manualSensor.isoRange)} | ${formatExposureRange(camera.manualSensor.exposureTimeRangeNs)}`}
      />
      <DiagnosticRow
        label="Max JPEG / RAW"
        value={`${formatSize(jpegStream?.maxResolution)} | ${formatSize(rawStream?.maxResolution)}`}
      />
      <DiagnosticRow
        label="CameraX Extensions"
        value={supportedExts.length > 0 ? supportedExts.join(', ') : 'none'}
      />
    </View>
  );
}

function DiagnosticRow({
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

async function ensureCameraPermission(): Promise<boolean> {
  if (Platform.OS !== 'android') {
    return true;
  }
  const hasPermission = await PermissionsAndroid.check(
    PermissionsAndroid.PERMISSIONS.CAMERA,
  );
  if (hasPermission) {
    return true;
  }
  const result = await PermissionsAndroid.request(
    PermissionsAndroid.PERMISSIONS.CAMERA,
  );
  return result === PermissionsAndroid.RESULTS.GRANTED;
}

function toFileUri(pathOrUri: string): string {
  if (/^(file|content|https?|data):/i.test(pathOrUri)) {
    return pathOrUri;
  }
  return `file://${pathOrUri}`;
}

function formatRange(range?: { min: number; max: number }): string {
  return range ? `${range.min}–${range.max}` : 'n/a';
}

function formatExposureRange(range?: { min: number; max: number }): string {
  if (!range) {
    return 'n/a';
  }
  const minUs = Math.round(range.min / 1000);
  const maxMs = Math.round(range.max / 1_000_000);
  return `${minUs}us–${maxMs}ms`;
}

function formatSize(size?: {
  width: number;
  height: number;
  megapixels: number;
}): string {
  return size ? `${size.width}x${size.height} (${size.megapixels}MP)` : 'n/a';
}

const styles = StyleSheet.create({
  root: {
    flex: 1,
    backgroundColor: '#050608',
  },
  content: {
    paddingHorizontal: 16,
    gap: 16,
  },
  title: {
    color: '#F9FAFB',
    fontSize: 22,
    fontWeight: '700',
  },
  subtitle: {
    color: '#9CA3AF',
    fontSize: 13,
  },
  previewFrame: {
    height: 260,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: '#1F2937',
    overflow: 'hidden',
  },
  previewContainer: {
    flex: 1,
  },
  capturedImageFrame: {
    height: 240,
    borderRadius: 8,
    borderWidth: 1,
    borderColor: '#1F2937',
    backgroundColor: '#050608',
    overflow: 'hidden',
  },
  capturedImage: {
    width: '100%',
    height: '100%',
  },
  actionRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 8,
  },
  card: {
    backgroundColor: '#11141A',
    borderRadius: 12,
    borderWidth: 1,
    borderColor: '#1F2937',
    padding: 16,
    gap: 12,
  },
  subCard: {
    backgroundColor: '#0B0E14',
    borderRadius: 8,
    borderWidth: 1,
    borderColor: '#1F2937',
    padding: 10,
    gap: 6,
  },
  subCardTitle: {
    color: '#93C5FD',
    fontSize: 13,
    fontWeight: '600',
  },
  cardHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  cardTitle: {
    color: '#F9FAFB',
    fontSize: 16,
    fontWeight: '600',
  },
  button: {
    backgroundColor: '#2563EB',
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 8,
  },
  buttonSecondary: {
    backgroundColor: '#374151',
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 8,
  },
  buttonDanger: {
    backgroundColor: '#DC2626',
  },
  buttonDisabled: {
    opacity: 0.5,
  },
  buttonText: {
    color: '#FFFFFF',
    fontSize: 13,
    fontWeight: '600',
  },
  metaText: {
    color: '#9CA3AF',
    fontSize: 13,
  },
  warningText: {
    color: '#FBBF24',
    fontSize: 13,
  },
  errorText: {
    color: '#F87171',
    fontSize: 13,
  },
  rows: {
    gap: 8,
  },
  row: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    gap: 12,
  },
  rowLabel: {
    color: '#9CA3AF',
    fontSize: 13,
  },
  rowValue: {
    color: '#E5E7EB',
    fontSize: 13,
    fontWeight: '500',
    flexShrink: 1,
    textAlign: 'right',
  },
});

export default App;
