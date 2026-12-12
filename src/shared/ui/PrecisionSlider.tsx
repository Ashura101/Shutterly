import React, { useMemo, useRef, useState } from 'react';
import {
  PanResponder,
  StyleSheet,
  Text,
  View,
  type GestureResponderEvent,
  type LayoutChangeEvent,
} from 'react-native';
import { colors, radii, spacing, typography } from '../theme/tokens';

export type PrecisionSliderProps = {
  value: number;
  min: number;
  max: number;
  step?: number;
  disabled?: boolean;
  label?: string;
  leftLabel?: string;
  rightLabel?: string;
  valueLabel?: string;
  accentColor?: string;
  tickCount?: number;
  onChange: (value: number, isFinal: boolean) => void;
  testID?: string;
};

const FALLBACK_TRACK_WIDTH = 240;
const THUMB_SIZE = 18;

/**
 * Reusable dark-glass horizontal precision slider for Pro manual dials (ISO, shutter, focus,
 * Kelvin WB, EV, peaking sensitivity, zebra threshold).
 */
export function PrecisionSlider({
  value,
  min,
  max,
  step,
  disabled = false,
  label,
  leftLabel,
  rightLabel,
  valueLabel,
  accentColor = colors.accentBright,
  tickCount = 9,
  onChange,
  testID,
}: PrecisionSliderProps): React.JSX.Element {
  const [trackWidth, setTrackWidth] = useState(FALLBACK_TRACK_WIDTH);

  const safeMin = Number.isFinite(min) ? min : 0;
  const safeMax = Number.isFinite(max) ? Math.max(safeMin, max) : safeMin;
  const span = safeMax - safeMin;
  const clampedValue =
    span <= 0
      ? safeMin
      : Math.min(safeMax, Math.max(safeMin, Number.isFinite(value) ? value : safeMin));
  const ratio = span > 0 ? (clampedValue - safeMin) / span : 0;

  const latestRef = useRef({
    min: safeMin,
    max: safeMax,
    step,
    disabled,
    trackWidth,
    onChange,
  });
  latestRef.current = {
    min: safeMin,
    max: safeMax,
    step,
    disabled,
    trackWidth,
    onChange,
  };

  const grantXRef = useRef(0);

  const mapXToValue = (localX: number): number => {
    const cur = latestRef.current;
    const width = Math.max(1, cur.trackWidth);
    const r = Math.min(1, Math.max(0, localX / width));
    let raw = cur.min + r * (cur.max - cur.min);
    if (cur.step != null && cur.step > 0) {
      raw = cur.min + Math.round((raw - cur.min) / cur.step) * cur.step;
    }
    return Math.min(cur.max, Math.max(cur.min, raw));
  };

  const panResponder = useMemo(
    () =>
      PanResponder.create({
        onStartShouldSetPanResponder: () => !latestRef.current.disabled,
        onMoveShouldSetPanResponder: () => !latestRef.current.disabled,
        onPanResponderTerminationRequest: () => false,
        onPanResponderGrant: (evt: GestureResponderEvent) => {
          grantXRef.current = evt.nativeEvent.locationX;
          latestRef.current.onChange(mapXToValue(evt.nativeEvent.locationX), false);
        },
        onPanResponderMove: (evt: GestureResponderEvent, gestureState) => {
          const targetX =
            gestureState.dx !== 0
              ? grantXRef.current + gestureState.dx
              : evt.nativeEvent.locationX;
          latestRef.current.onChange(mapXToValue(targetX), false);
        },
        onPanResponderRelease: (evt: GestureResponderEvent, gestureState) => {
          const targetX =
            gestureState.dx !== 0
              ? grantXRef.current + gestureState.dx
              : evt.nativeEvent.locationX;
          latestRef.current.onChange(mapXToValue(targetX), true);
        },
        onPanResponderTerminate: () => {
          // No-op; latest intermediate value already emitted
        },
      }),
    [],
  );

  const handleLayout = (event: LayoutChangeEvent) => {
    const width = event.nativeEvent.layout.width;
    if (width > 0 && Math.abs(width - trackWidth) > 1) {
      setTrackWidth(width);
    }
  };

  const thumbLeft = Math.max(
    0,
    Math.min(trackWidth - THUMB_SIZE, ratio * (trackWidth - THUMB_SIZE)),
  );
  const ticks = Array.from({ length: Math.max(2, tickCount) }, (_, idx) => idx);

  return (
    <View testID={testID} style={[styles.root, disabled && styles.disabled]}>
      {(label != null || valueLabel != null) && (
        <View style={styles.headerRow}>
          {label != null ? <Text style={styles.labelText}>{label}</Text> : <View />}
          {valueLabel != null && (
            <Text style={[styles.valueText, { color: accentColor }]}>
              {valueLabel}
            </Text>
          )}
        </View>
      )}

      <View
        testID={testID ? `${testID}-track` : undefined}
        onLayout={handleLayout}
        style={styles.trackTouchArea}
        {...panResponder.panHandlers}>
        <View pointerEvents="none" style={styles.ticksRow}>
          {ticks.map(idx => (
            <View
              key={idx}
              style={[
                styles.tick,
                idx === 0 || idx === ticks.length - 1 || idx === Math.floor(ticks.length / 2)
                  ? styles.tickMajor
                  : null,
              ]}
            />
          ))}
        </View>
        <View pointerEvents="none" style={styles.trackBg}>
          <View
            style={[
              styles.trackFill,
              { width: `${Math.round(ratio * 100)}%`, backgroundColor: accentColor },
            ]}
          />
        </View>
        <View
          pointerEvents="none"
          style={[
            styles.thumb,
            { left: thumbLeft, backgroundColor: accentColor },
          ]}
        />
      </View>

      {(leftLabel != null || rightLabel != null) && (
        <View style={styles.boundsRow}>
          <Text style={styles.boundText}>{leftLabel ?? ''}</Text>
          <Text style={styles.boundText}>{rightLabel ?? ''}</Text>
        </View>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  root: {
    gap: spacing.xs,
  },
  disabled: {
    opacity: 0.45,
  },
  headerRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  labelText: {
    ...typography.label,
    color: colors.textSecondary,
  },
  valueText: {
    ...typography.monoChip,
  },
  trackTouchArea: {
    height: 34,
    justifyContent: 'center',
  },
  ticksRow: {
    position: 'absolute',
    left: THUMB_SIZE / 2,
    right: THUMB_SIZE / 2,
    top: 3,
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'flex-end',
  },
  tick: {
    width: 1,
    height: 5,
    backgroundColor: 'rgba(255, 255, 255, 0.22)',
  },
  tickMajor: {
    height: 8,
    backgroundColor: 'rgba(255, 255, 255, 0.48)',
  },
  trackBg: {
    height: 4,
    borderRadius: radii.pill,
    backgroundColor: 'rgba(255, 255, 255, 0.20)',
    overflow: 'hidden',
    marginTop: 6,
  },
  trackFill: {
    height: '100%',
    borderRadius: radii.pill,
  },
  thumb: {
    position: 'absolute',
    top: 10,
    width: THUMB_SIZE,
    height: THUMB_SIZE,
    borderRadius: THUMB_SIZE / 2,
    borderWidth: 2,
    borderColor: colors.void,
  },
  boundsRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
  },
  boundText: {
    ...typography.caption,
    color: colors.textMuted,
    fontVariant: ['tabular-nums'],
  },
});