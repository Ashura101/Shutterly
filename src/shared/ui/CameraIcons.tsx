import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { colors } from '../theme/tokens';

type IconProps = {
  color?: string;
  size?: number;
};

/** Crisp geometric flash / torch glyph rendered with pure React Native views. */
export function FlashIcon({
  mode,
  color = colors.textPrimary,
}: {
  mode: 'OFF' | 'AUTO' | 'ON' | 'TORCH';
  color?: string;
}): React.JSX.Element {
  const effectiveColor =
    mode === 'ON' || mode === 'TORCH'
      ? colors.accentBright
      : mode === 'AUTO'
        ? colors.textPrimary
        : colors.textSecondary;
  const resolved = color !== colors.textPrimary ? color : effectiveColor;

  return (
    <View style={styles.box18}>
      {/* Upper lightning slant */}
      <View
        style={[
          styles.boltTop,
          {
            borderBottomColor: resolved,
          },
        ]}
      />
      {/* Lower lightning slant */}
      <View
        style={[
          styles.boltBottom,
          {
            borderTopColor: resolved,
          },
        ]}
      />
      {mode === 'OFF' && (
        <View style={[styles.slash, { backgroundColor: colors.danger }]} />
      )}
      {mode === 'TORCH' && (
        <View style={[styles.torchBeam, { backgroundColor: colors.accentBright }]} />
      )}
    </View>
  );
}

/** 3x3 grid icon. */
export function GridIcon({
  active = false,
  color,
}: {
  active?: boolean;
  color?: string;
}): React.JSX.Element {
  const stroke = color ?? (active ? colors.accentBright : colors.textPrimary);
  return (
    <View style={[styles.gridFrame, { borderColor: stroke }]}>
      <View style={[styles.gridV1, { backgroundColor: stroke }]} />
      <View style={[styles.gridV2, { backgroundColor: stroke }]} />
      <View style={[styles.gridH1, { backgroundColor: stroke }]} />
      <View style={[styles.gridH2, { backgroundColor: stroke }]} />
    </View>
  );
}

/** Horizon level icon. */
export function LevelIcon({
  active = false,
  color,
}: {
  active?: boolean;
  color?: string;
}): React.JSX.Element {
  const stroke = color ?? (active ? colors.accentBright : colors.textPrimary);
  return (
    <View style={styles.box18}>
      <View style={[styles.levelRing, { borderColor: stroke }]}>
        <View style={[styles.levelBar, { backgroundColor: stroke }]} />
        <View style={[styles.levelDot, { backgroundColor: stroke }]} />
      </View>
    </View>
  );
}

/** Stopwatch timer icon. */
export function TimerIcon({
  active = false,
  color,
}: {
  active?: boolean;
  color?: string;
}): React.JSX.Element {
  const stroke = color ?? (active ? colors.accentBright : colors.textPrimary);
  return (
    <View style={styles.box18}>
      <View style={[styles.timerTop, { backgroundColor: stroke }]} />
      <View style={[styles.timerRing, { borderColor: stroke }]}>
        <View style={[styles.timerHand, { backgroundColor: stroke }]} />
      </View>
    </View>
  );
}

/** Front/rear camera flip arrows icon. */
export function FlipCameraIcon({
  color = colors.textPrimary,
}: IconProps): React.JSX.Element {
  return (
    <View style={styles.box20}>
      <View style={[styles.flipArc, { borderColor: color }]} />
      <View style={[styles.flipArrowTop, { borderLeftColor: color }]} />
      <View style={[styles.flipArrowBottom, { borderRightColor: color }]} />
    </View>
  );
}

/** Sliders / settings icon for Diagnostics & Settings modal trigger. */
export function SettingsSlidersIcon({
  color = colors.textPrimary,
}: IconProps): React.JSX.Element {
  return (
    <View style={styles.slidersWrap}>
      <View style={styles.sliderRow}>
        <View style={[styles.sliderTrack, { backgroundColor: color }]} />
        <View style={[styles.sliderKnobLeft, { backgroundColor: color }]} />
      </View>
      <View style={styles.sliderRow}>
        <View style={[styles.sliderTrack, { backgroundColor: color }]} />
        <View style={[styles.sliderKnobRight, { backgroundColor: color }]} />
      </View>
      <View style={styles.sliderRow}>
        <View style={[styles.sliderTrack, { backgroundColor: color }]} />
        <View style={[styles.sliderKnobCenter, { backgroundColor: color }]} />
      </View>
    </View>
  );
}

/** Pause double-bar icon for active video recording. */
export function PauseIcon({
  color = colors.textPrimary,
}: IconProps): React.JSX.Element {
  return (
    <View style={styles.pauseRow}>
      <View style={[styles.pauseBar, { backgroundColor: color }]} />
      <View style={[styles.pauseBar, { backgroundColor: color }]} />
    </View>
  );
}

/** Play / resume triangle icon for paused video recording. */
export function PlayIcon({
  color = colors.textPrimary,
}: IconProps): React.JSX.Element {
  return <View style={[styles.playTriangle, { borderLeftColor: color }]} />;
}

/** Close X icon. */
export function CloseIcon({
  color = colors.textPrimary,
}: IconProps): React.JSX.Element {
  return (
    <View style={styles.box18}>
      <View style={[styles.closeLineA, { backgroundColor: color }]} />
      <View style={[styles.closeLineB, { backgroundColor: color }]} />
    </View>
  );
}

/** Compact badge label icon (e.g. `4:3`, `16:9`, `1:1`). */
export function AspectIcon({
  ratio,
  color = colors.textPrimary,
}: {
  ratio: string;
  color?: string;
}): React.JSX.Element {
  return (
    <Text numberOfLines={1} style={[styles.aspectText, { color }]}>
      {ratio === 'full' ? 'FULL' : ratio}
    </Text>
  );
}

/** Luminance histogram bars icon. */
export function HistogramIcon({
  active = false,
  color,
}: {
  active?: boolean;
  color?: string;
}): React.JSX.Element {
  const fill = color ?? (active ? colors.accentBright : colors.textPrimary);
  return (
    <View style={styles.histogramRow}>
      <View style={[styles.histBar, styles.histBar1, { backgroundColor: fill }]} />
      <View style={[styles.histBar, styles.histBar2, { backgroundColor: fill }]} />
      <View style={[styles.histBar, styles.histBar3, { backgroundColor: fill }]} />
      <View style={[styles.histBar, styles.histBar4, { backgroundColor: fill }]} />
      <View style={[styles.histBar, styles.histBar5, { backgroundColor: fill }]} />
    </View>
  );
}

/** Custom presets bookmark / stacked card icon. */
export function PresetsIcon({
  active = false,
  color,
}: {
  active?: boolean;
  color?: string;
}): React.JSX.Element {
  const stroke = color ?? (active ? colors.accentBright : colors.textPrimary);
  return (
    <View style={styles.box18}>
      <View style={[styles.presetCardBack, { borderColor: stroke }]} />
      <View style={[styles.presetCardFront, { borderColor: stroke }]} />
    </View>
  );
}

/** Padlock icon for AF-L / AE-L state. */
export function LockIcon({
  locked = false,
  color,
}: {
  locked?: boolean;
  color?: string;
}): React.JSX.Element {
  const stroke = color ?? (locked ? colors.accentBright : colors.textSecondary);
  return (
    <View style={styles.lockWrap}>
      <View
        style={[
          styles.lockShackle,
          { borderColor: stroke },
          !locked && styles.lockShackleOpen,
        ]}
      />
      <View style={[styles.lockBody, { backgroundColor: stroke }]} />
    </View>
  );
}

/** Burst stacked frames icon. */
export function BurstIcon({
  active = false,
  color,
}: {
  active?: boolean;
  color?: string;
}): React.JSX.Element {
  const stroke = color ?? (active ? colors.accentBright : colors.textPrimary);
  return (
    <View style={styles.box18}>
      <View style={[styles.burstBack, { borderColor: stroke }]} />
      <View style={[styles.burstFront, { borderColor: stroke }]} />
    </View>
  );
}

/** Microphone icon for audio input status. */
export function MicIcon({
  muted = false,
  color,
}: {
  muted?: boolean;
  color?: string;
}): React.JSX.Element {
  const stroke = color ?? (muted ? colors.warning : colors.textPrimary);
  return (
    <View style={styles.box18}>
      <View style={[styles.micHead, { backgroundColor: stroke }]} />
      <View style={[styles.micStand, { backgroundColor: stroke }]} />
      {muted && <View style={[styles.slash, { backgroundColor: colors.danger }]} />}
    </View>
  );
}

/** Info badge icon for metadata inspector. */
export function InfoIcon({
  color = colors.textPrimary,
}: IconProps): React.JSX.Element {
  return (
    <View style={[styles.infoCircle, { borderColor: color }]}>
      <Text style={[styles.infoGlyph, { color }]}>i</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  box18: {
    width: 18,
    height: 18,
    alignItems: 'center',
    justifyContent: 'center',
  },
  box20: {
    width: 20,
    height: 20,
    alignItems: 'center',
    justifyContent: 'center',
  },
  boltTop: {
    width: 0,
    height: 0,
    borderLeftWidth: 5,
    borderRightWidth: 2,
    borderBottomWidth: 8,
    borderLeftColor: 'transparent',
    borderRightColor: 'transparent',
    transform: [{ translateX: -1 }, { translateY: 1 }],
  },
  boltBottom: {
    width: 0,
    height: 0,
    borderLeftWidth: 2,
    borderRightWidth: 5,
    borderTopWidth: 8,
    borderLeftColor: 'transparent',
    borderRightColor: 'transparent',
    transform: [{ translateX: 1 }, { translateY: -1 }],
  },
  slash: {
    position: 'absolute',
    width: 20,
    height: 2,
    borderRadius: 1,
    transform: [{ rotate: '-45deg' }],
  },
  torchBeam: {
    position: 'absolute',
    top: 0,
    width: 10,
    height: 2,
    borderRadius: 1,
  },
  gridFrame: {
    width: 16,
    height: 16,
    borderWidth: 1.5,
    borderRadius: 2,
    overflow: 'hidden',
  },
  gridV1: {
    position: 'absolute',
    left: 4,
    top: 0,
    bottom: 0,
    width: 1.2,
  },
  gridV2: {
    position: 'absolute',
    right: 4,
    top: 0,
    bottom: 0,
    width: 1.2,
  },
  gridH1: {
    position: 'absolute',
    top: 4,
    left: 0,
    right: 0,
    height: 1.2,
  },
  gridH2: {
    position: 'absolute',
    bottom: 4,
    left: 0,
    right: 0,
    height: 1.2,
  },
  levelRing: {
    width: 16,
    height: 16,
    borderRadius: 8,
    borderWidth: 1.5,
    alignItems: 'center',
    justifyContent: 'center',
  },
  levelBar: {
    width: 10,
    height: 1.5,
    borderRadius: 1,
  },
  levelDot: {
    position: 'absolute',
    width: 4,
    height: 4,
    borderRadius: 2,
  },
  timerTop: {
    width: 6,
    height: 2,
    borderRadius: 1,
    marginBottom: 1,
  },
  timerRing: {
    width: 14,
    height: 14,
    borderRadius: 7,
    borderWidth: 1.5,
    alignItems: 'center',
    justifyContent: 'center',
  },
  timerHand: {
    width: 1.5,
    height: 5,
    borderRadius: 1,
    transform: [{ translateY: -1.5 }],
  },
  flipArc: {
    width: 16,
    height: 16,
    borderRadius: 8,
    borderWidth: 1.8,
    borderTopColor: 'transparent',
    borderBottomColor: 'transparent',
  },
  flipArrowTop: {
    position: 'absolute',
    top: 1,
    right: 2,
    width: 0,
    height: 0,
    borderTopWidth: 4,
    borderBottomWidth: 4,
    borderLeftWidth: 5,
    borderTopColor: 'transparent',
    borderBottomColor: 'transparent',
  },
  flipArrowBottom: {
    position: 'absolute',
    bottom: 1,
    left: 2,
    width: 0,
    height: 0,
    borderTopWidth: 4,
    borderBottomWidth: 4,
    borderRightWidth: 5,
    borderTopColor: 'transparent',
    borderBottomColor: 'transparent',
  },
  slidersWrap: {
    width: 16,
    height: 14,
    justifyContent: 'space-between',
  },
  sliderRow: {
    height: 4,
    justifyContent: 'center',
  },
  sliderTrack: {
    height: 1.5,
    borderRadius: 1,
    width: 16,
    opacity: 0.85,
  },
  sliderKnobLeft: {
    position: 'absolute',
    left: 2,
    width: 4,
    height: 4,
    borderRadius: 2,
  },
  sliderKnobRight: {
    position: 'absolute',
    right: 2,
    width: 4,
    height: 4,
    borderRadius: 2,
  },
  sliderKnobCenter: {
    position: 'absolute',
    left: 6,
    width: 4,
    height: 4,
    borderRadius: 2,
  },
  pauseRow: {
    flexDirection: 'row',
    gap: 4,
    alignItems: 'center',
    justifyContent: 'center',
  },
  pauseBar: {
    width: 4,
    height: 14,
    borderRadius: 1.5,
  },
  playTriangle: {
    width: 0,
    height: 0,
    marginLeft: 3,
    borderTopWidth: 7,
    borderBottomWidth: 7,
    borderLeftWidth: 12,
    borderTopColor: 'transparent',
    borderBottomColor: 'transparent',
  },
  closeLineA: {
    position: 'absolute',
    width: 14,
    height: 2,
    borderRadius: 1,
    transform: [{ rotate: '45deg' }],
  },
  closeLineB: {
    position: 'absolute',
    width: 14,
    height: 2,
    borderRadius: 1,
    transform: [{ rotate: '-45deg' }],
  },
  aspectText: {
    fontSize: 10,
    lineHeight: 12,
    fontWeight: '700',
    letterSpacing: -0.2,
  },
  histogramRow: {
    width: 16,
    height: 15,
    flexDirection: 'row',
    alignItems: 'flex-end',
    justifyContent: 'space-between',
  },
  histBar: {
    width: 2,
    borderRadius: 1,
  },
  histBar1: { height: 6 },
  histBar2: { height: 12 },
  histBar3: { height: 9 },
  histBar4: { height: 14 },
  histBar5: { height: 5 },
  presetCardBack: {
    position: 'absolute',
    top: 2,
    right: 2,
    width: 11,
    height: 12,
    borderWidth: 1.4,
    borderRadius: 2,
  },
  presetCardFront: {
    position: 'absolute',
    bottom: 2,
    left: 2,
    width: 11,
    height: 12,
    borderWidth: 1.4,
    borderRadius: 2,
    backgroundColor: colors.surface,
  },
  lockWrap: {
    width: 12,
    height: 14,
    alignItems: 'center',
    justifyContent: 'flex-end',
  },
  lockShackle: {
    width: 8,
    height: 6,
    borderTopLeftRadius: 4,
    borderTopRightRadius: 4,
    borderWidth: 1.5,
    borderBottomWidth: 0,
    marginBottom: -1,
  },
  lockShackleOpen: {
    transform: [{ translateY: -1.5 }],
  },
  lockBody: {
    width: 10,
    height: 7,
    borderRadius: 1.5,
  },
  burstBack: {
    position: 'absolute',
    top: 2,
    left: 2,
    width: 11,
    height: 11,
    borderWidth: 1.4,
    borderRadius: 2,
  },
  burstFront: {
    position: 'absolute',
    bottom: 2,
    right: 2,
    width: 11,
    height: 11,
    borderWidth: 1.4,
    borderRadius: 2,
    backgroundColor: colors.surface,
  },
  micHead: {
    width: 6,
    height: 10,
    borderRadius: 3,
  },
  micStand: {
    width: 2,
    height: 4,
    marginTop: 1,
    borderRadius: 1,
  },
  infoCircle: {
    width: 16,
    height: 16,
    borderRadius: 8,
    borderWidth: 1.5,
    alignItems: 'center',
    justifyContent: 'center',
  },
  infoGlyph: {
    fontSize: 10,
    lineHeight: 12,
    fontWeight: '700',
  },
});
