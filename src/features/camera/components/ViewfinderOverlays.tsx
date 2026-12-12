import React, { useMemo, useRef } from 'react';
import {
  PanResponder,
  StyleSheet,
  Text,
  View,
  type GestureResponderEvent,
} from 'react-native';
import {
  colors,
  formatExposureEv,
  radii,
  spacing,
  typography,
  zIndex,
} from '../../../shared';
import type {
  ExposureDisplayState,
  FocusReticleState,
  ViewfinderFrame,
} from '../types';

export type ViewfinderOverlaysProps = {
  frame: ViewfinderFrame;
  gridEnabled: boolean;
  levelEnabled: boolean;
  levelOffsetDegrees: number;
  isLevel: boolean;
  isFlat: boolean;
  focusReticle: FocusReticleState | null;
  exposure: ExposureDisplayState;
  onChangeExposureIndex: (index: number, isFinal: boolean) => void;
  onSetReticleInteracting: (interacting: boolean) => void;
  countdownRemaining: number | null;
  shutterFlashVisible: boolean;
};

const RETICLE_SIZE = 68;
const EV_TRACK_WIDTH = 132;

export function ViewfinderOverlays({
  frame,
  gridEnabled,
  levelEnabled,
  levelOffsetDegrees,
  isLevel,
  isFlat,
  focusReticle,
  exposure,
  onChangeExposureIndex,
  onSetReticleInteracting,
  countdownRemaining,
  shutterFlashVisible,
}: ViewfinderOverlaysProps): React.JSX.Element | null {
  if (frame.width <= 0 || frame.height <= 0) {
    return null;
  }

  return (
    <View
      pointerEvents="box-none"
      style={[
        styles.frameBox,
        {
          left: frame.left,
          top: frame.top,
          width: frame.width,
          height: frame.height,
        },
      ]}>
      {gridEnabled && (
        <View
          testID="viewfinder-grid-overlay"
          pointerEvents="none"
          style={StyleSheet.absoluteFill}>
          <View style={[styles.gridVertical, styles.gridThird1]} />
          <View style={[styles.gridVertical, styles.gridThird2]} />
          <View style={[styles.gridHorizontal, styles.gridThird1Y]} />
          <View style={[styles.gridHorizontal, styles.gridThird2Y]} />
        </View>
      )}

      {levelEnabled && (
        <HorizonLevelOverlay
          levelOffsetDegrees={levelOffsetDegrees}
          isLevel={isLevel}
          isFlat={isFlat}
        />
      )}

      {focusReticle?.visible && (
        <FocusReticleWithEvSlider
          frame={frame}
          reticle={focusReticle}
          exposure={exposure}
          onChangeExposureIndex={onChangeExposureIndex}
          onSetReticleInteracting={onSetReticleInteracting}
        />
      )}

      {countdownRemaining != null && (
        <View
          testID="countdown-overlay"
          pointerEvents="none"
          style={styles.countdownOverlay}>
          <Text testID="countdown-value" style={styles.countdownNumber}>
            {countdownRemaining}
          </Text>
          <Text style={styles.countdownHint}>Tap shutter to cancel</Text>
        </View>
      )}

      {shutterFlashVisible && (
        <View
          testID="shutter-flash-overlay"
          pointerEvents="none"
          style={styles.shutterFlash}
        />
      )}
    </View>
  );
}

function HorizonLevelOverlay({
  levelOffsetDegrees,
  isLevel,
  isFlat,
}: {
  levelOffsetDegrees: number;
  isLevel: boolean;
  isFlat: boolean;
}): React.JSX.Element {
  const barColor = isLevel ? colors.success : colors.horizonLine;
  return (
    <View
      testID="viewfinder-level-overlay"
      pointerEvents="none"
      style={styles.levelCenter}>
      <View style={styles.levelTrack}>
        <View style={styles.levelWingLeft} />
        <View style={styles.levelWingRight} />
        {!isFlat && (
          <View
            testID="horizon-level-bar"
            style={[
              styles.levelBar,
              {
                backgroundColor: barColor,
                transform: [{ rotate: `${levelOffsetDegrees}deg` }],
              },
            ]}
          />
        )}
      </View>
      <Text
        testID="horizon-level-readout"
        style={[
          styles.levelReadout,
          isLevel && { color: colors.success },
        ]}>
        {isFlat
          ? 'FLAT'
          : `${levelOffsetDegrees >= 0 ? '+' : ''}${levelOffsetDegrees.toFixed(1)}°`}
      </Text>
    </View>
  );
}

function FocusReticleWithEvSlider({
  frame,
  reticle,
  exposure,
  onChangeExposureIndex,
  onSetReticleInteracting,
}: {
  frame: ViewfinderFrame;
  reticle: FocusReticleState;
  exposure: ExposureDisplayState;
  onChangeExposureIndex: (index: number, isFinal: boolean) => void;
  onSetReticleInteracting: (interacting: boolean) => void;
}): React.JSX.Element {
  const margin = RETICLE_SIZE / 2 + 12;
  const centerX = Math.min(
    Math.max(reticle.normalizedX * frame.width, margin),
    Math.max(margin, frame.width - margin),
  );
  const centerY = Math.min(
    Math.max(reticle.normalizedY * frame.height, margin),
    Math.max(margin, frame.height - margin - 48),
  );

  const reticleColor = getReticleColor(reticle.state);
  const evRatio =
    exposure.maxIndex > exposure.minIndex
      ? (exposure.exposureCompensationIndex - exposure.minIndex) /
        (exposure.maxIndex - exposure.minIndex)
      : 0.5;

  const sliderContainerWidth = EV_TRACK_WIDTH + spacing.sm * 2;
  const sliderHalfWidth = sliderContainerWidth / 2;
  const sliderLeft = Math.min(
    Math.max(centerX - sliderHalfWidth, 12),
    Math.max(12, frame.width - sliderContainerWidth - 12),
  );
  const sliderTop = centerY + RETICLE_SIZE / 2 + 12;

  const exposureRef = useRef(exposure);
  exposureRef.current = exposure;
  const onChangeRef = useRef(onChangeExposureIndex);
  onChangeRef.current = onChangeExposureIndex;
  const onInteractingRef = useRef(onSetReticleInteracting);
  onInteractingRef.current = onSetReticleInteracting;

  const grantLocalXRef = useRef(EV_TRACK_WIDTH / 2);

  const mapLocalXToEvIndex = (localX: number): number => {
    const exp = exposureRef.current;
    const ratio = Math.min(1, Math.max(0, localX / EV_TRACK_WIDTH));
    return Math.round(exp.minIndex + ratio * (exp.maxIndex - exp.minIndex));
  };

  const evPanResponder = useMemo(
    () =>
      PanResponder.create({
        onStartShouldSetPanResponder: () => exposureRef.current.isSupported,
        onMoveShouldSetPanResponder: () => exposureRef.current.isSupported,
        onPanResponderTerminationRequest: () => false,
        onPanResponderGrant: (evt: GestureResponderEvent) => {
          onInteractingRef.current(true);
          grantLocalXRef.current = evt.nativeEvent.locationX;
          onChangeRef.current(
            mapLocalXToEvIndex(evt.nativeEvent.locationX),
            false,
          );
        },
        onPanResponderMove: (evt: GestureResponderEvent, gestureState) => {
          const targetX =
            gestureState.dx !== 0
              ? grantLocalXRef.current + gestureState.dx
              : evt.nativeEvent.locationX;
          onChangeRef.current(mapLocalXToEvIndex(targetX), false);
        },
        onPanResponderRelease: (evt: GestureResponderEvent, gestureState) => {
          const targetX =
            gestureState.dx !== 0
              ? grantLocalXRef.current + gestureState.dx
              : evt.nativeEvent.locationX;
          onChangeRef.current(mapLocalXToEvIndex(targetX), true);
          onInteractingRef.current(false);
        },
        onPanResponderTerminate: () => {
          onInteractingRef.current(false);
        },
      }),
    [],
  );

  return (
    <>
      <View
        testID="tap-focus-reticle"
        pointerEvents="none"
        style={[
          styles.reticleBox,
          {
            left: centerX - RETICLE_SIZE / 2,
            top: centerY - RETICLE_SIZE / 2,
            borderColor: reticleColor,
          },
        ]}>
        <View style={[styles.reticleCenterDot, { backgroundColor: reticleColor }]} />
        {reticle.isFixedFocus && (
          <View style={styles.fixedFocusBadge}>
            <Text style={styles.fixedFocusBadgeText}>AE • FIXED</Text>
          </View>
        )}
      </View>

      {exposure.isSupported && (
        <View
          testID="inline-ev-slider"
          style={[
            styles.evSliderContainer,
            {
              left: sliderLeft,
              top: sliderTop,
            },
          ]}>
          <View
            testID="inline-ev-track-area"
            style={styles.evTrackTouchArea}
            {...evPanResponder.panHandlers}>
            <View pointerEvents="none" style={styles.evTrack}>
              <View
                style={[
                  styles.evThumb,
                  { left: Math.max(0, Math.min(EV_TRACK_WIDTH - 14, evRatio * (EV_TRACK_WIDTH - 14))) },
                ]}
              />
            </View>
          </View>
          <Text testID="inline-ev-value" style={styles.evLabel}>
            {formatExposureEv(exposure.exposureCompensationEv)}
          </Text>
        </View>
      )}
    </>
  );
}

function getReticleColor(state: FocusReticleState['state']): string {
  switch (state) {
    case 'LOCKED':
      return colors.success;
    case 'FAILED':
      return colors.danger;
    case 'FIXED_FOCUS':
      return colors.textPrimary;
    case 'FOCUSING':
    default:
      return colors.accentBright;
  }
}

const styles = StyleSheet.create({
  frameBox: {
    position: 'absolute',
    overflow: 'hidden',
    zIndex: zIndex.overlay,
  },
  gridVertical: {
    position: 'absolute',
    top: 0,
    bottom: 0,
    width: StyleSheet.hairlineWidth * 2,
    backgroundColor: colors.gridLine,
  },
  gridHorizontal: {
    position: 'absolute',
    left: 0,
    right: 0,
    height: StyleSheet.hairlineWidth * 2,
    backgroundColor: colors.gridLine,
  },
  gridThird1: {
    left: '33.333%',
  },
  gridThird2: {
    left: '66.667%',
  },
  gridThird1Y: {
    top: '33.333%',
  },
  gridThird2Y: {
    top: '66.667%',
  },
  levelCenter: {
    position: 'absolute',
    top: '50%',
    left: '50%',
    width: 140,
    height: 44,
    marginLeft: -70,
    marginTop: -22,
    alignItems: 'center',
    justifyContent: 'center',
  },
  levelTrack: {
    width: 120,
    height: 20,
    alignItems: 'center',
    justifyContent: 'center',
  },
  levelWingLeft: {
    position: 'absolute',
    left: 0,
    width: 18,
    height: 2,
    backgroundColor: colors.horizonReference,
  },
  levelWingRight: {
    position: 'absolute',
    right: 0,
    width: 18,
    height: 2,
    backgroundColor: colors.horizonReference,
  },
  levelBar: {
    width: 68,
    height: 2.5,
    borderRadius: 2,
  },
  levelReadout: {
    ...typography.caption,
    color: colors.textPrimary,
    backgroundColor: colors.scrim,
    paddingHorizontal: spacing.xs,
    borderRadius: radii.xs,
  },
  reticleBox: {
    position: 'absolute',
    width: RETICLE_SIZE,
    height: RETICLE_SIZE,
    borderWidth: 1.8,
    borderRadius: radii.sm,
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: zIndex.reticle,
  },
  reticleCenterDot: {
    width: 5,
    height: 5,
    borderRadius: 3,
  },
  fixedFocusBadge: {
    position: 'absolute',
    top: -18,
    backgroundColor: colors.scrimStrong,
    paddingHorizontal: spacing.xs,
    paddingVertical: 1,
    borderRadius: radii.xs,
  },
  fixedFocusBadgeText: {
    ...typography.caption,
    fontSize: 9,
    color: colors.textPrimary,
  },
  evSliderContainer: {
    position: 'absolute',
    width: EV_TRACK_WIDTH + spacing.sm * 2,
    alignItems: 'center',
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.md,
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.sm,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    zIndex: zIndex.reticle,
  },
  evTrackTouchArea: {
    width: EV_TRACK_WIDTH,
    height: 24,
    justifyContent: 'center',
    paddingHorizontal: 2,
  },
  evTrack: {
    width: '100%',
    height: 3,
    borderRadius: 2,
    backgroundColor: 'rgba(255, 255, 255, 0.35)',
    justifyContent: 'center',
  },
  evThumb: {
    position: 'absolute',
    width: 14,
    height: 14,
    borderRadius: 7,
    backgroundColor: colors.accentBright,
    borderWidth: 1.5,
    borderColor: colors.void,
  },
  evLabel: {
    ...typography.monoChip,
    fontSize: 11,
    color: colors.accentBright,
    marginTop: 2,
  },
  countdownOverlay: {
    position: 'absolute',
    top: 0,
    right: 0,
    bottom: 0,
    left: 0,
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: 'rgba(5, 6, 8, 0.25)',
    zIndex: zIndex.hud,
  },
  countdownNumber: {
    ...typography.display,
    fontSize: 84,
    lineHeight: 92,
    color: colors.textPrimary,
  },
  countdownHint: {
    ...typography.label,
    color: colors.textPrimary,
    backgroundColor: colors.scrimStrong,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.xs,
    borderRadius: radii.pill,
    marginTop: spacing.sm,
  },
  shutterFlash: {
    position: 'absolute',
    top: 0,
    right: 0,
    bottom: 0,
    left: 0,
    backgroundColor: 'rgba(255, 255, 255, 0.28)',
    zIndex: zIndex.hud,
  },
});
