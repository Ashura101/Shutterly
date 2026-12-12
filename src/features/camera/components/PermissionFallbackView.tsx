import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { colors, PillControl, radii, spacing, typography } from '../../../shared';
import type { PermissionStatus } from '../types';

export type PermissionFallbackViewProps = {
  nativeAvailable: boolean;
  cameraPermission: PermissionStatus;
  onRequestPermission: () => void;
  onOpenSettings: () => void;
  onOpenDiagnostics: () => void;
};

export function PermissionFallbackView({
  nativeAvailable,
  cameraPermission,
  onRequestPermission,
  onOpenSettings,
  onOpenDiagnostics,
}: PermissionFallbackViewProps): React.JSX.Element {
  const isBlocked = cameraPermission === 'blocked';
  const isChecking = cameraPermission === 'checking';

  const title = !nativeAvailable
    ? 'Camera Engine Unavailable'
    : isChecking
      ? 'Preparing Camera...'
      : isBlocked
        ? 'Camera Access Blocked'
        : 'Camera Permission Required';

  const body = !nativeAvailable
    ? 'NativeCamera TurboModule is unavailable in this runtime. Hardware diagnostics can still be inspected.'
    : isChecking
      ? 'Checking Android camera permissions and inspecting hardware capabilities.'
      : isBlocked
        ? 'Camera permission was permanently denied. Enable Camera access in Android Settings to use the viewfinder.'
        : 'Shutterly needs access to your device camera to render the live viewfinder and capture photos or videos.';

  return (
    <View testID="camera-permission-fallback" style={styles.container}>
      <View style={styles.card}>
        <Text style={styles.title}>{title}</Text>
        <Text style={styles.body}>{body}</Text>

        {nativeAvailable && !isChecking && (
          <View style={styles.actions}>
            {isBlocked ? (
              <PillControl
                testID="open-settings-permission-button"
                tone="accent"
                selected
                label="Open App Settings"
                onPress={onOpenSettings}
              />
            ) : (
              <PillControl
                testID="grant-camera-permission-button"
                tone="accent"
                selected
                label="Grant Camera Access"
                onPress={onRequestPermission}
              />
            )}
          </View>
        )}

        <View style={styles.secondaryRow}>
          <PillControl
            testID="fallback-open-diagnostics-button"
            label="Open Diagnostics"
            onPress={onOpenDiagnostics}
          />
        </View>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: colors.canvas,
    alignItems: 'center',
    justifyContent: 'center',
    padding: spacing.xl,
  },
  card: {
    width: '100%',
    maxWidth: 380,
    backgroundColor: colors.surface,
    borderRadius: radii.lg,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
    padding: spacing.xl,
    gap: spacing.md,
    alignItems: 'center',
  },
  title: {
    ...typography.title,
    color: colors.textPrimary,
    textAlign: 'center',
  },
  body: {
    ...typography.body,
    color: colors.textSecondary,
    textAlign: 'center',
  },
  actions: {
    marginTop: spacing.xs,
  },
  secondaryRow: {
    marginTop: spacing.xs,
  },
});
