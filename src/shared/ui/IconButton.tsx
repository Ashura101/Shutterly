import React from 'react';
import {
  Pressable,
  StyleSheet,
  Text,
  View,
  type StyleProp,
  type ViewStyle,
} from 'react-native';
import { colors, hitSlop, radii, spacing, typography } from '../theme/tokens';
import { RotationAwareIcon } from './RotationAwareIcon';

export type IconButtonSize = 'sm' | 'md' | 'lg';

export type IconButtonProps = {
  icon: React.ReactNode;
  badgeText?: string;
  active?: boolean;
  disabled?: boolean;
  size?: IconButtonSize;
  orientationDegrees?: number;
  onPress: () => void;
  accessibilityLabel: string;
  testID?: string;
  style?: StyleProp<ViewStyle>;
};

const SIZE_DIMENSIONS: Record<IconButtonSize, number> = {
  sm: 36,
  md: 42,
  lg: 50,
};

/**
 * Circular dark-glass HUD icon button with optional rotation-aware wrapper and small corner badge.
 */
export function IconButton({
  icon,
  badgeText,
  active = false,
  disabled = false,
  size = 'md',
  orientationDegrees = 0,
  onPress,
  accessibilityLabel,
  testID,
  style,
}: IconButtonProps): React.JSX.Element {
  const dimension = SIZE_DIMENSIONS[size];

  return (
    <Pressable
      testID={testID}
      disabled={disabled}
      hitSlop={hitSlop}
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel}
      accessibilityState={{ selected: active, disabled }}
      style={({ pressed }) => [
        styles.base,
        {
          width: dimension,
          height: dimension,
          borderRadius: dimension / 2,
        },
        active ? styles.active : styles.idle,
        disabled && styles.disabled,
        pressed && !disabled && styles.pressed,
        style,
      ]}>
      <RotationAwareIcon orientationDegrees={orientationDegrees}>
        <View style={styles.iconCenter}>{icon}</View>
      </RotationAwareIcon>
      {badgeText != null && badgeText.length > 0 && (
        <View style={styles.badge}>
          <Text numberOfLines={1} style={styles.badgeText}>
            {badgeText}
          </Text>
        </View>
      )}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  base: {
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1,
  },
  idle: {
    backgroundColor: colors.glass,
    borderColor: colors.glassBorder,
  },
  active: {
    backgroundColor: colors.glassActive,
    borderColor: colors.accent,
  },
  disabled: {
    opacity: 0.4,
  },
  pressed: {
    opacity: 0.78,
  },
  iconCenter: {
    alignItems: 'center',
    justifyContent: 'center',
  },
  badge: {
    position: 'absolute',
    right: -2,
    bottom: -2,
    minWidth: 16,
    height: 15,
    paddingHorizontal: spacing.xs - 1,
    borderRadius: radii.pill,
    backgroundColor: colors.accent,
    alignItems: 'center',
    justifyContent: 'center',
  },
  badgeText: {
    ...typography.caption,
    fontSize: 9,
    lineHeight: 11,
    fontWeight: '700',
    color: colors.textOnAccent,
  },
});
