import React, { useCallback, useEffect, useState } from 'react';
import {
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
  getRuntimeDiagnostics,
  isNativeDiagnosticsAvailable,
  type RuntimeDiagnostics,
} from './src/native';

type DiagnosticsState =
  | { status: 'loading' }
  | { status: 'unavailable'; message: string }
  | { status: 'error'; message: string }
  | { status: 'ready'; data: RuntimeDiagnostics };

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

  useEffect(() => {
    runPing();
  }, [runPing]);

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
        New Architecture TurboModule + Fabric Smoke Validation
      </Text>

      <View style={styles.previewFrame}>
        <CameraPreviewContainer
          testID="fabric-preview-container"
          style={styles.previewContainer}
          overlayLabel="Fabric Preview Container Ready (Standby)"
          isActive={false}
          resizeMode="cover"
        />
      </View>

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
    </ScrollView>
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
    height: 220,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: '#1F2937',
    overflow: 'hidden',
  },
  previewContainer: {
    flex: 1,
  },
  card: {
    backgroundColor: '#11141A',
    borderRadius: 12,
    borderWidth: 1,
    borderColor: '#1F2937',
    padding: 16,
    gap: 12,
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
    paddingVertical: 6,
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
