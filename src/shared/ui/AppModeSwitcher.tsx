import React from 'react';
import {
  Pressable,
  StyleSheet,
  Text,
  View,
  type StyleProp,
  type ViewStyle,
} from 'react-native';
import { APP_MODES, type AppMode } from '../navigation/appModes';
import { colors, radii, spacing, typography, zIndex } from '../theme/tokens';

export type AppModeSwitcherProps = {
  mode: AppMode;
  onSelectMode: (mode: AppMode) => void;
  style?: StyleProp<ViewStyle>;
  testID?: string;
};

/**
 * Top-level mode rail rendered by App.tsx so users can move between the Camera/Pro studio and
 * Guided Photography without cross-feature imports. Sits along the right edge so it never covers
 * the camera utility bar or bottom shutter docks.
 */
export function AppModeSwitcher({
  mode,
  onSelectMode,
  style,
  testID = 'app-mode-switcher',
}: AppModeSwitcherProps): React.JSX.Element {
  return (
    <View testID={testID} pointerEvents="box-none" style={[styles.wrapper, style]}>
      <View style={styles.rail}>
        {APP_MODES.map(option => {
          const selected = option.id === mode;
          return (
            <Pressable
              key={option.id}
              testID={`app-mode-${option.id.toLowerCase()}-button`}
              accessibilityRole="button"
              accessibilityLabel={option.accessibilityLabel}
              accessibilityState={{ selected }}
              onPress={() => {
                onSelectMode(option.id);
              }}
              style={({ pressed }) => [
                styles.option,
                selected && styles.optionSelected,
                pressed && styles.optionPressed,
              ]}>
              <View
                style={[
                  styles.dot,
                  selected ? styles.dotSelected : styles.dotIdle,
                ]}
              />
              <Text
                numberOfLines={1}
                style={[
                  styles.label,
                  selected ? styles.labelSelected : styles.labelIdle,
                ]}>
                {option.label}
              </Text>
            </Pressable>
          );
        })}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  wrapper: {
    position: 'absolute',
    right: 0,
    top: '34%',
    zIndex: zIndex.modal,
  },
  rail: {
    backgroundColor: colors.scrimStrong,
    borderTopLeftRadius: radii.md,
    borderBottomLeftRadius: radii.md,
    borderWidth: 1,
    borderRightWidth: 0,
    borderColor: colors.glassBorder,
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.xs,
    gap: spacing.xs,
  },
  option: {
    minWidth: 62,
    alignItems: 'center',
    justifyContent: 'center',
    gap: 3,
    borderRadius: radii.sm,
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.sm,
  },
  optionSelected: {
    backgroundColor: colors.glassActive,
    borderWidth: 1,
    borderColor: colors.accent,
  },
  optionPressed: {
    opacity: 0.75,
  },
  dot: {
    width: 6,
    height: 6,
    borderRadius: 3,
  },
  dotSelected: {
    backgroundColor: colors.accentBright,
  },
  dotIdle: {
    backgroundColor: colors.textMuted,
  },
  label: {
    ...typography.caption,
    fontWeight: '700',
    letterSpacing: 0.2,
  },
  labelSelected: {
    color: colors.accentBright,
  },
  labelIdle: {
    color: colors.textSecondary,
  },
});
