import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { GuidanceUpdatedEvent } from '../../../native';
import {
  colors,
  PillControl,
  radii,
  spacing,
  typography,
  zIndex,
} from '../../../shared';
import {
  describeAutoCaptureState,
  describeGuidanceCues,
  describePoseCorrection,
  formatConfidencePercent,
  formatMatchScorePercent,
  isCountdownActive,
  type CueTone,
} from '../guidanceCopy';

export type LiveGuidanceHudProps = {
  guidance: GuidanceUpdatedEvent | null;
  sessionActive: boolean;
  autoCaptureEnabled: boolean;
  isPreviewActive: boolean;
  activeReferenceReady: boolean;
  isStartingSession: boolean;
  isStoppingSession: boolean;
  isCapturing: boolean;
  bottomInset?: number;
  onHeightChange?: (height: number) => void;
  onStartSession: () => void;
  onStopSession: () => void;
  onToggleAutoCapture: () => void;
  onManualCapture: () => void;
};

function scoreColor(score: number): string {
  if (score >= 0.78) {
    return colors.success;
  }
  if (score >= 0.45) {
    return colors.accentBright;
  }
  return colors.textMuted;
}

function cueToneColor(tone: CueTone): string {
  if (tone === 'good') {
    return colors.success;
  }
  if (tone === 'adjust') {
    return colors.accentBright;
  }
  return colors.textMuted;
}

export function LiveGuidanceHud({
  guidance,
  sessionActive,
  autoCaptureEnabled,
  isPreviewActive,
  activeReferenceReady,
  isStartingSession,
  isStoppingSession,
  isCapturing,
  bottomInset = 0,
  onHeightChange,
  onStartSession,
  onStopSession,
  onToggleAutoCapture,
  onManualCapture,
}: LiveGuidanceHudProps): React.JSX.Element {
  const score = guidance?.overallScore ?? 0;
  const confidence = guidance?.confidence ?? 0;
  const cues = describeGuidanceCues(guidance);
  const ringColor = scoreColor(score);
  const countdownActive = isCountdownActive(guidance);
  const countdownSeconds = guidance?.countdownSeconds ?? 0;
  const autoState = guidance?.autoCaptureState ?? 'DISABLED';
  const poseHint = describePoseCorrection(guidance);
  const canStart = activeReferenceReady && isPreviewActive && !isStartingSession;
  const canCapture = sessionActive && isPreviewActive && !isCapturing;

  return (
    <View
      testID="guided-guidance-hud"
      pointerEvents="box-none"
      onLayout={event => {
        onHeightChange?.(event.nativeEvent.layout.height);
      }}
      style={[
        styles.wrapper,
        { paddingBottom: Math.max(bottomInset, spacing.md) + spacing.sm },
      ]}>
      <View style={styles.hudCard}>
        <View style={styles.topRow}>
          <View
            testID="guided-score-ring"
            style={[styles.scoreRing, { borderColor: ringColor }]}>
            <Text testID="guided-score-value" style={styles.scoreValue}>
              {formatMatchScorePercent(score)}
            </Text>
            <Text style={styles.scoreLabel}>MATCH</Text>
          </View>

          <View style={styles.statusColumn}>
            <View style={styles.statusRow}>
              <Text testID="guided-auto-capture-state" style={styles.autoState}>
                {describeAutoCaptureState(autoState, autoCaptureEnabled)}
              </Text>
              <Text
                testID="guided-confidence-value"
                style={styles.confidenceText}>
                {`Pose ${formatConfidencePercent(confidence)}`}
              </Text>
            </View>
            <View style={styles.meterTrack}>
              <View
                testID="guided-score-meter-fill"
                style={[
                  styles.meterFill,
                  {
                    width: `${Math.round(Math.min(1, Math.max(0, score)) * 100)}%`,
                    backgroundColor: ringColor,
                  },
                ]}
              />
            </View>
            {countdownActive && (
              <View
                testID="guided-countdown-indicator"
                style={styles.countdownBadge}>
                <View style={styles.countdownDot} />
                <Text style={styles.countdownText}>
                  {`Hold still — capturing in ${Math.max(0, countdownSeconds)}s`}
                </Text>
              </View>
            )}
            <Text testID="guided-pose-hint" style={styles.poseHint}>
              {poseHint}
            </Text>
          </View>
        </View>

        <View style={styles.cueRow}>
          {cues.map(cue => (
            <View
              key={cue.key}
              testID={`guided-cue-${cue.key}`}
              style={[
                styles.cueChip,
                { borderColor: cueToneColor(cue.tone) },
              ]}>
              <Text style={styles.cueLabel}>{cue.label}</Text>
              <Text
                style={[
                  styles.cueValue,
                  { color: cueToneColor(cue.tone) },
                ]}>
                {cue.value}
              </Text>
            </View>
          ))}
        </View>

        <View style={styles.controlRow}>
          <PillControl
            testID="guided-auto-capture-toggle"
            compact
            selected={autoCaptureEnabled}
            tone="accent"
            disabled={!sessionActive}
            label={`Auto Capture ${autoCaptureEnabled ? 'ON' : 'OFF'}`}
            onPress={onToggleAutoCapture}
            accessibilityLabel={`Auto capture ${autoCaptureEnabled ? 'on' : 'off'}`}
          />
          {sessionActive ? (
            <PillControl
              testID="guided-stop-session-button"
              compact
              tone="danger"
              disabled={isStoppingSession}
              label={isStoppingSession ? 'Stopping…' : 'End Session'}
              onPress={onStopSession}
              accessibilityLabel="End guided session"
            />
          ) : (
            <PillControl
              testID="guided-start-session-button"
              compact
              tone="accent"
              selected
              disabled={!canStart}
              label={isStartingSession ? 'Starting…' : 'Start Session'}
              onPress={onStartSession}
              accessibilityLabel="Start guided session"
            />
          )}
          <PillControl
            testID="guided-manual-shutter-button"
            compact
            tone="accent"
            selected
            disabled={!canCapture}
            label={isCapturing ? 'Capturing…' : 'Capture'}
            onPress={onManualCapture}
            accessibilityLabel="Capture guided photo manually"
          />
        </View>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  wrapper: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 0,
    paddingHorizontal: spacing.md,
    zIndex: zIndex.hud,
  },
  hudCard: {
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.lg,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    padding: spacing.md,
    gap: spacing.sm,
  },
  topRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
  },
  scoreRing: {
    width: 76,
    height: 76,
    borderRadius: 38,
    borderWidth: 6,
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: colors.surfaceMuted,
  },
  scoreValue: {
    ...typography.title,
    color: colors.textPrimary,
    fontVariant: ['tabular-nums'],
  },
  scoreLabel: {
    ...typography.caption,
    fontSize: 9,
    lineHeight: 11,
    color: colors.textSecondary,
    fontWeight: '700',
    letterSpacing: 0.6,
  },
  statusColumn: {
    flex: 1,
    gap: spacing.xs,
  },
  statusRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
  },
  autoState: {
    ...typography.label,
    color: colors.textPrimary,
    flexShrink: 1,
  },
  confidenceText: {
    ...typography.caption,
    color: colors.textSecondary,
    fontVariant: ['tabular-nums'],
  },
  meterTrack: {
    height: 6,
    borderRadius: radii.pill,
    backgroundColor: 'rgba(255, 255, 255, 0.14)',
    overflow: 'hidden',
  },
  meterFill: {
    height: '100%',
    borderRadius: radii.pill,
  },
  countdownBadge: {
    flexDirection: 'row',
    alignItems: 'center',
    alignSelf: 'flex-start',
    gap: spacing.xs,
    backgroundColor: colors.accent,
    borderRadius: radii.pill,
    paddingHorizontal: spacing.sm,
    paddingVertical: 3,
  },
  countdownDot: {
    width: 6,
    height: 6,
    borderRadius: 3,
    backgroundColor: colors.textOnAccent,
  },
  countdownText: {
    ...typography.caption,
    color: colors.textOnAccent,
    fontWeight: '700',
  },
  poseHint: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  cueRow: {
    flexDirection: 'row',
    gap: spacing.xs,
  },
  cueChip: {
    flex: 1,
    borderRadius: radii.md,
    borderWidth: 1,
    backgroundColor: 'rgba(255, 255, 255, 0.04)',
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    gap: 2,
  },
  cueLabel: {
    ...typography.caption,
    fontSize: 10,
    lineHeight: 12,
    color: colors.textMuted,
    fontWeight: '700',
    letterSpacing: 0.4,
  },
  cueValue: {
    ...typography.caption,
    fontWeight: '700',
  },
  controlRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    alignItems: 'center',
    gap: spacing.xs,
  },
});
