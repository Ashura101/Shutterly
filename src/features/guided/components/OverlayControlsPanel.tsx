import React from 'react';
import { ScrollView, StyleSheet, Text, View } from 'react-native';
import {
  colors,
  PillControl,
  PrecisionSlider,
  radii,
  spacing,
  typography,
  zIndex,
} from '../../../shared';
import {
  formatOverlayDegrees,
  formatOverlayOffset,
  formatOverlayPercent,
  formatOverlayScale,
  OVERLAY_OFFSET_LIMIT_PX,
  OVERLAY_OPACITY_MAX,
  OVERLAY_OPACITY_MIN,
  OVERLAY_ROTATION_MAX,
  OVERLAY_ROTATION_MIN,
  OVERLAY_SCALE_MAX,
  OVERLAY_SCALE_MIN,
} from '../guidedGeometry';
import type {
  OverlayDisplayMode,
  OverlayTransform,
  OverlayTransformPatch,
} from '../types';

export type OverlayControlsPanelProps = {
  transform: OverlayTransform;
  mode: OverlayDisplayMode;
  cutoutAvailable: boolean;
  onModeChange: (mode: OverlayDisplayMode) => void;
  onTransformChange: (patch: OverlayTransformPatch) => void;
  onRotateQuarterTurn: (direction?: 1 | -1) => void;
  onReset: () => void;
  style?: object;
};

export function OverlayControlsPanel({
  transform,
  mode,
  cutoutAvailable,
  onModeChange,
  onTransformChange,
  onRotateQuarterTurn,
  onReset,
  style,
}: OverlayControlsPanelProps): React.JSX.Element {
  const effectiveMode: OverlayDisplayMode =
    mode === 'CUTOUT' && !cutoutAvailable ? 'FULL' : mode;

  return (
    <View testID="guided-overlay-controls" style={[styles.panel, style]}>
      <ScrollView
        style={styles.scroll}
        showsVerticalScrollIndicator={false}
        nestedScrollEnabled
        contentContainerStyle={styles.content}>
        <View style={styles.headerRow}>
        <Text style={styles.title}>Reference Overlay</Text>
        <PillControl
          testID="guided-overlay-reset-button"
          compact
          label="Reset"
          onPress={onReset}
          accessibilityLabel="Reset overlay transform"
        />
      </View>

      <View style={styles.modeRow}>
        <PillControl
          testID="guided-overlay-mode-full-button"
          compact
          selected={effectiveMode === 'FULL'}
          label="Full Image"
          onPress={() => {
            onModeChange('FULL');
          }}
          accessibilityLabel="Show full reference image overlay"
        />
        <PillControl
          testID="guided-overlay-mode-cutout-button"
          compact
          selected={effectiveMode === 'CUTOUT'}
          disabled={!cutoutAvailable}
          label="Person Cutout"
          onPress={() => {
            onModeChange('CUTOUT');
          }}
          accessibilityLabel={
            cutoutAvailable
              ? 'Show person-only reference cutout'
              : 'Person cutout is not available for this reference'
          }
        />
      </View>
      {!cutoutAvailable && (
        <Text testID="guided-cutout-unavailable-hint" style={styles.hint}>
          Run reference analysis to generate the person-only cutout.
        </Text>
      )}

      <PrecisionSlider
        testID="guided-overlay-opacity-slider"
        label="Opacity"
        min={OVERLAY_OPACITY_MIN}
        max={OVERLAY_OPACITY_MAX}
        step={0.05}
        value={transform.opacity}
        valueLabel={formatOverlayPercent(transform.opacity)}
        onChange={value => {
          onTransformChange({ opacity: value });
        }}
      />

      <PrecisionSlider
        testID="guided-overlay-scale-slider"
        label="Scale"
        min={OVERLAY_SCALE_MIN}
        max={OVERLAY_SCALE_MAX}
        step={0.05}
        value={transform.scale}
        valueLabel={formatOverlayScale(transform.scale)}
        onChange={value => {
          onTransformChange({ scale: value });
        }}
      />

      <View style={styles.rotationRow}>
        <View style={styles.rotationHeader}>
          <View style={styles.rotateButtons}>
            <PillControl
              testID="guided-overlay-rotate-left-button"
              compact
              label="−90°"
              onPress={() => {
                onRotateQuarterTurn(-1);
              }}
              accessibilityLabel="Rotate overlay left 90 degrees"
            />
            <PillControl
              testID="guided-overlay-rotate-right-button"
              compact
              label="+90°"
              onPress={() => {
                onRotateQuarterTurn(1);
              }}
              accessibilityLabel="Rotate overlay right 90 degrees"
            />
          </View>
          <Text style={styles.rotationValue}>
            {formatOverlayDegrees(transform.rotationDegrees)}
          </Text>
        </View>
        <PrecisionSlider
          testID="guided-overlay-rotation-slider"
          min={OVERLAY_ROTATION_MIN}
          max={OVERLAY_ROTATION_MAX}
          step={1}
          value={transform.rotationDegrees}
          onChange={value => {
            onTransformChange({ rotationDegrees: value });
          }}
        />
      </View>

      <PrecisionSlider
        testID="guided-overlay-offset-x-slider"
        label="X Offset"
        min={-OVERLAY_OFFSET_LIMIT_PX}
        max={OVERLAY_OFFSET_LIMIT_PX}
        step={1}
        value={transform.offsetX}
        valueLabel={formatOverlayOffset(transform.offsetX)}
        leftLabel="Left"
        rightLabel="Right"
        onChange={value => {
          onTransformChange({ offsetX: value });
        }}
      />

      <PrecisionSlider
        testID="guided-overlay-offset-y-slider"
        label="Y Offset"
        min={-OVERLAY_OFFSET_LIMIT_PX}
        max={OVERLAY_OFFSET_LIMIT_PX}
        step={1}
        value={transform.offsetY}
        valueLabel={formatOverlayOffset(transform.offsetY)}
        leftLabel="Up"
        rightLabel="Down"
        onChange={value => {
          onTransformChange({ offsetY: value });
        }}
      />
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  panel: {
    width: 232,
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.lg,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    overflow: 'hidden',
    zIndex: zIndex.hud,
  },
  scroll: {
    flexShrink: 1,
  },
  content: {
    padding: spacing.md,
    gap: spacing.sm,
  },
  headerRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
  },
  title: {
    ...typography.label,
    color: colors.textPrimary,
    flexShrink: 1,
  },
  modeRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    flexWrap: 'wrap',
  },
  hint: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  rotationRow: {
    gap: spacing.xxs,
  },
  rotationHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  rotateButtons: {
    flexDirection: 'row',
    gap: spacing.xs,
  },
  rotationValue: {
    ...typography.monoChip,
    color: colors.accentBright,
  },
});
