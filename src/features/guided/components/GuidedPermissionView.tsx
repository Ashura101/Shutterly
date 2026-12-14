import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import {
  colors,
  PillControl,
  radii,
  spacing,
  typography,
} from '../../../shared';
import type { PermissionStatus } from '../types';

export type GuidedPermissionViewProps = {
  nativeCameraAvailable: boolean;
  nativeGuidedAvailable: boolean;
  cameraPermission: PermissionStatus;
  onRequestPermission: () => void;
  onOpenSettings: () => void;
};

export function GuidedPermissionView({
  nativeCameraAvailable,
  nativeGuidedAvailable,
  cameraPermission,
  onRequestPermission,
  onOpenSettings,
}: GuidedPermissionViewProps): React.JSX.Element {
  const unavailable = !nativeCameraAvailable || !nativeGuidedAvailable;
  const isBlocked = cameraPermission === 'blocked';
  const isChecking = cameraPermission === 'checking';

  const title = !nativeCameraAvailable
    ? 'Camera Engine Unavailable'
    : !nativeGuidedAvailable
      ? 'Guided Engine Unavailable'
      : isChecking
        ? 'Preparing Guided Studio…'
        : isBlocked
          ? 'Camera Access Blocked'
          : 'Camera Permission Required';

  const body = !nativeCameraAvailable
    ? 'NativeCamera TurboModule is unavailable in this runtime, so the guided viewfinder cannot start.'
    : !nativeGuidedAvailable
      ? 'NativeGuided TurboModule is unavailable in this runtime. Reference analysis and live pose guidance need the native guided engine.'
      : isChecking
        ? 'Checking camera access before loading reference photos and pose guidance.'
        : isBlocked
          ? 'Camera permission was permanently denied. Enable Camera access in Android Settings to shoot guided photos.'
          : 'Shutterly uses the camera to overlay your reference and score live pose alignment entirely on-device.';

  return (
    <View testID="guided-permission-view" style={styles.container}>
      <View style={styles.card}>
        <Text testID="guided-permission-title" style={styles.title}>
          {title}
        </Text>
        <Text style={styles.body}>{body}</Text>
        {!unavailable && !isChecking && (
          <View style={styles.actions}>
            {isBlocked ? (
              <PillControl
                testID="guided-open-settings-button"
                tone="accent"
                selected
                label="Open App Settings"
                onPress={onOpenSettings}
              />
            ) : (
              <PillControl
                testID="guided-grant-camera-button"
                tone="accent"
                selected
                label="Grant Camera Access"
                onPress={onRequestPermission}
              />
            )}
          </View>
        )}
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
});
