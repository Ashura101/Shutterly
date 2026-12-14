import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { GuidedReference } from '../../../native';
import {
  colors,
  PillControl,
  radii,
  spacing,
  typography,
  zIndex,
} from '../../../shared';
import { describeReferenceReadiness } from '../guidanceCopy';

export type GuidedTopBarProps = {
  topInset: number;
  reference: GuidedReference | undefined;
  sessionActive: boolean;
  attemptsCount: number;
  lensFacing: 'BACK' | 'FRONT';
  overlayControlsVisible: boolean;
  onOpenLibrary: () => void;
  onOpenCompare: () => void;
  onFlipCamera: () => void;
  onToggleOverlayControls: () => void;
};

export function GuidedTopBar({
  topInset,
  reference,
  sessionActive,
  attemptsCount,
  lensFacing,
  overlayControlsVisible,
  onOpenLibrary,
  onOpenCompare,
  onFlipCamera,
  onToggleOverlayControls,
}: GuidedTopBarProps): React.JSX.Element {
  return (
    <View
      testID="guided-top-bar"
      pointerEvents="box-none"
      style={[styles.wrapper, { paddingTop: topInset + spacing.sm }]}>
      <View style={styles.firstRow}>
        <PillControl
          testID="guided-open-library-button"
          compact
          tone="accent"
          label="References"
          onPress={onOpenLibrary}
          accessibilityLabel="Open reference library"
        />
        <View style={styles.referenceWrap}>
          <Text
            testID="guided-active-reference-title"
            numberOfLines={1}
            style={styles.referenceTitle}>
            {reference?.title ?? 'No reference selected'}
          </Text>
          <Text
            testID="guided-active-reference-status"
            numberOfLines={1}
            style={styles.referenceStatus}>
            {describeReferenceReadiness(reference)}
          </Text>
        </View>
      </View>

      <View style={styles.secondRow}>
        <PillControl
          testID="guided-flip-camera-button"
          compact
          label={lensFacing === 'FRONT' ? 'Front Camera' : 'Rear Camera'}
          onPress={onFlipCamera}
          accessibilityLabel={`Switch camera, currently ${lensFacing.toLowerCase()}`}
        />
        <PillControl
          testID="guided-toggle-overlay-controls-button"
          compact
          tone="accent"
          selected={overlayControlsVisible}
          label="Overlay Controls"
          onPress={onToggleOverlayControls}
          accessibilityLabel="Toggle reference overlay transform controls"
        />
        <PillControl
          testID="guided-open-compare-button"
          compact
          label={
            attemptsCount > 0
              ? `Compare (${attemptsCount})`
              : sessionActive
                ? 'Compare'
                : 'Session Gallery'
          }
          onPress={onOpenCompare}
          accessibilityLabel="Open session comparison"
        />
      </View>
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
    gap: spacing.xs,
    zIndex: zIndex.hud,
  },
  firstRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
  },
  referenceWrap: {
    flex: 1,
    minWidth: 0,
  },
  referenceTitle: {
    ...typography.label,
    color: colors.textPrimary,
  },
  referenceStatus: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  secondRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    alignItems: 'center',
    gap: spacing.xs,
  },
});
