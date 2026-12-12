import React, { useEffect, useRef } from 'react';
import {
  Animated,
  Easing,
  type StyleProp,
  type ViewStyle,
} from 'react-native';

export type RotationAwareIconProps = {
  /** Target rotation angle in degrees (typically `0`, `90`, `180`, or `270`). */
  orientationDegrees: number;
  children: React.ReactNode;
  style?: StyleProp<ViewStyle>;
  animated?: boolean;
  durationMs?: number;
  testID?: string;
};

/**
 * Computes the target cumulative angle closest to `currentDegrees` so wrapping between `270°` and
 * `0°` animates across `90°` rather than spinning `270°` backward.
 */
export function computeShortestRotationDegrees(
  currentDegrees: number,
  targetDegrees: number,
): number {
  const current = Number.isFinite(currentDegrees) ? currentDegrees : 0;
  const target = Number.isFinite(targetDegrees) ? targetDegrees : 0;
  let delta = ((target - current + 180) % 360 + 360) % 360 - 180;
  if (delta === -180) {
    delta = 180;
  }
  return current + delta;
}

/**
 * Wraps HUD icons/badges so they rotate smoothly to stay upright when the user rotates the device
 * into landscape or inverted orientations while the camera viewfinder remains anchored.
 */
export function RotationAwareIcon({
  orientationDegrees,
  children,
  style,
  animated = true,
  durationMs = 180,
  testID,
}: RotationAwareIconProps): React.JSX.Element {
  const currentAngleRef = useRef<number>(orientationDegrees);
  const animatedValue = useRef(new Animated.Value(orientationDegrees)).current;

  useEffect(() => {
    const nextTarget = computeShortestRotationDegrees(
      currentAngleRef.current,
      orientationDegrees,
    );
    currentAngleRef.current = nextTarget;

    if (!animated) {
      animatedValue.setValue(nextTarget);
      return;
    }

    const animation = Animated.timing(animatedValue, {
      toValue: nextTarget,
      duration: durationMs,
      easing: Easing.out(Easing.cubic),
      useNativeDriver: true,
    });
    animation.start();
    return () => {
      animation.stop();
    };
  }, [animated, animatedValue, durationMs, orientationDegrees]);

  const rotate = animatedValue.interpolate({
    inputRange: [-3600, 0, 3600],
    outputRange: ['-3600deg', '0deg', '3600deg'],
  });

  return (
    <Animated.View
      testID={testID}
      style={[style, { transform: [{ rotate }] }]}>
      {children}
    </Animated.View>
  );
}
