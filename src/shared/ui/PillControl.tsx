import React from 'react';
import {
  Pressable,
  StyleSheet,
  Text,
  View,
  type StyleProp,
  type TextStyle,
  type ViewStyle,
} from 'react-native';
import { colors, hitSlop, radii, spacing, typography } from '../theme/tokens';

export type PillControlTone = 'default' | 'accent' | 'danger' | 'success';

export type PillControlProps = {
  label: string;
  selected?: boolean;
  disabled?: boolean;
  tone?: PillControlTone;
  compact?: boolean;
  leftSlot?: React.ReactNode;
  onPress?: () => void;
  accessibilityLabel?: string;
  testID?: string;
  style?: StyleProp<ViewStyle>;
  textStyle?: StyleProp<TextStyle>;
};

/**
 * Compact dark-glass pill control used for zoom chips (`0.6×`, `1×`, `3×`), mode toggles,
 * timer/aspect badges, and recording status pills.
 */
export function PillControl({
  label,
  selected = false,
  disabled = false,
  tone = 'default',
  compact = false,
  leftSlot,
  onPress,
  accessibilityLabel,
  testID,
  style,
  textStyle,
}: PillControlProps): React.JSX.Element {
  const isInteractive = onPress != null && !disabled;

  const containerToneStyle = getContainerToneStyle(tone, selected);
  const labelToneStyle = getLabelToneStyle(tone, selected);

  const content = (
    <View
      style={[
        styles.pill,
        compact && styles.pillCompact,
        containerToneStyle,
        disabled && styles.pillDisabled,
        style,
      ]}>
      {leftSlot != null && <View style={styles.leftSlot}>{leftSlot}</View>}
      <Text
        numberOfLines={1}
        style={[
          styles.label,
          compact && styles.labelCompact,
          labelToneStyle,
          textStyle,
        ]}>
        {label}
      </Text>
    </View>
  );

  if (onPress == null) {
    return (
      <View testID={testID} accessibilityLabel={accessibilityLabel ?? label}>
        {content}
      </View>
    );
  }

  return (
    <Pressable
      testID={testID}
      disabled={!isInteractive}
      hitSlop={hitSlop}
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel ?? label}
      accessibilityState={{ selected, disabled }}>
      {({ pressed }) => (
        <View style={pressed && isInteractive ? styles.pressed : undefined}>
          {content}
        </View>
      )}
    </Pressable>
  );
}

function getContainerToneStyle(
  tone: PillControlTone,
  selected: boolean,
): ViewStyle {
  if (tone === 'danger') {
    return {
      backgroundColor: selected ? colors.recordRedActive : colors.recordScrim,
      borderColor: colors.recordRed,
    };
  }
  if (tone === 'success') {
    return {
      backgroundColor: selected ? colors.success : colors.successScrim,
      borderColor: colors.success,
    };
  }
  if (tone === 'accent' || selected) {
    return {
      backgroundColor: selected ? colors.accent : colors.glassActive,
      borderColor: colors.accent,
    };
  }
  return {
    backgroundColor: colors.glass,
    borderColor: colors.glassBorder,
  };
}

function getLabelToneStyle(tone: PillControlTone, selected: boolean): TextStyle {
  if (tone === 'danger') {
    return { color: colors.textPrimary };
  }
  if (tone === 'success') {
    return { color: selected ? colors.textOnAccent : colors.success };
  }
  if (selected) {
    return { color: colors.textOnAccent };
  }
  if (tone === 'accent') {
    return { color: colors.accentBright };
  }
  return { color: colors.textPrimary };
}

const styles = StyleSheet.create({
  pill: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.pill,
    borderWidth: 1,
    paddingHorizontal: spacing.md,
    paddingVertical: 6,
    minHeight: 32,
  },
  pillCompact: {
    paddingHorizontal: spacing.sm,
    paddingVertical: 4,
    minHeight: 26,
  },
  pillDisabled: {
    opacity: 0.45,
  },
  leftSlot: {
    marginRight: spacing.xs,
  },
  label: {
    ...typography.monoChip,
  },
  labelCompact: {
    ...typography.caption,
    fontWeight: '700',
  },
  pressed: {
    opacity: 0.8,
  },
});
