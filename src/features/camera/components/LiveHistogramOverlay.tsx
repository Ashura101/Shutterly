import React from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import type { HistogramUpdatedEvent, MonitoringStatus } from '../../../native';
import { colors, radii, spacing, typography, zIndex } from '../../../shared';

export type LiveHistogramOverlayProps = {
  topOffset: number;
  monitoringStatus: MonitoringStatus;
  histogram: HistogramUpdatedEvent | null;
  onToggleRgb: () => void;
};

const MAX_BAR_HEIGHT = 36;

/**
 * Compact dark-glass live 64-bin luminance/RGB histogram overlay rendered from throttled native
 * `onHistogramUpdated` telemetry (never touches raw camera image buffers).
 */
export function LiveHistogramOverlay({
  topOffset,
  monitoringStatus,
  histogram,
  onToggleRgb,
}: LiveHistogramOverlayProps): React.JSX.Element | null {
  if (!monitoringStatus.histogramEnabled) {
    return null;
  }

  const bins = histogram?.bins ?? Array.from({ length: 64 }, () => 0);
  const showRgb =
    monitoringStatus.rgbHistogramEnabled &&
    histogram?.redBins != null &&
    histogram?.greenBins != null &&
    histogram?.blueBins != null;

  const meanPct = Math.round((histogram?.meanLuminance ?? 0) * 100);
  const hasShadowClip = (histogram?.shadowClippingRatio ?? 0) > 0.02;
  const hasHighlightClip = (histogram?.highlightClippingRatio ?? 0) > 0.02;

  return (
    <Pressable
      testID="live-histogram-overlay"
      onPress={onToggleRgb}
      accessibilityRole="button"
      accessibilityLabel="Toggle RGB or luminance histogram"
      style={[styles.card, { top: topOffset }]}>
      <View style={styles.headerRow}>
        <Text style={styles.modeLabel}>
          {monitoringStatus.rgbHistogramEnabled ? 'RGB' : 'LUMA'}
        </Text>
        <View style={styles.clipIndicators}>
          <View
            testID="histogram-shadow-clip-dot"
            style={[
              styles.clipDot,
              {
                backgroundColor: hasShadowClip
                  ? colors.primaryAction
                  : colors.borderSubtle,
              },
            ]}
          />
          <View
            testID="histogram-highlight-clip-dot"
            style={[
              styles.clipDot,
              {
                backgroundColor: hasHighlightClip
                  ? colors.recordRed
                  : colors.borderSubtle,
              },
            ]}
          />
          <Text testID="histogram-mean-readout" style={styles.meanText}>
            {`${meanPct}%`}
          </Text>
        </View>
      </View>

      <View style={styles.plotArea}>
        {bins.map((value, idx) => {
          const height = Math.max(1, Math.round(value * MAX_BAR_HEIGHT));
          return (
            <View key={idx} style={styles.binColumn}>
              {showRgb ? (
                <>
                  <View
                    style={[
                      styles.binBarOverlay,
                      styles.redBar,
                      {
                        height: Math.max(
                          1,
                          Math.round((histogram?.redBins?.[idx] ?? 0) * MAX_BAR_HEIGHT),
                        ),
                      },
                    ]}
                  />
                  <View
                    style={[
                      styles.binBarOverlay,
                      styles.greenBar,
                      {
                        height: Math.max(
                          1,
                          Math.round((histogram?.greenBins?.[idx] ?? 0) * MAX_BAR_HEIGHT),
                        ),
                      },
                    ]}
                  />
                  <View
                    style={[
                      styles.binBarOverlay,
                      styles.blueBar,
                      {
                        height: Math.max(
                          1,
                          Math.round((histogram?.blueBins?.[idx] ?? 0) * MAX_BAR_HEIGHT),
                        ),
                      },
                    ]}
                  />
                </>
              ) : (
                <View style={[styles.binBar, { height }]} />
              )}
            </View>
          );
        })}
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  card: {
    position: 'absolute',
    right: spacing.md,
    width: 148,
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.sm,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    gap: 4,
    zIndex: zIndex.hud,
  },
  headerRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  modeLabel: {
    ...typography.caption,
    fontSize: 9,
    fontWeight: '700',
    color: colors.accentBright,
  },
  clipIndicators: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
  },
  clipDot: {
    width: 5,
    height: 5,
    borderRadius: 2.5,
  },
  meanText: {
    ...typography.caption,
    fontSize: 9,
    color: colors.textSecondary,
    fontVariant: ['tabular-nums'],
  },
  plotArea: {
    height: MAX_BAR_HEIGHT,
    flexDirection: 'row',
    alignItems: 'flex-end',
    justifyContent: 'space-between',
    gap: 0.5,
  },
  binColumn: {
    flex: 1,
    height: MAX_BAR_HEIGHT,
    justifyContent: 'flex-end',
    alignItems: 'center',
  },
  binBar: {
    width: '100%',
    backgroundColor: 'rgba(249, 250, 251, 0.78)',
    borderTopLeftRadius: 0.5,
    borderTopRightRadius: 0.5,
  },
  binBarOverlay: {
    position: 'absolute',
    bottom: 0,
    left: 0,
    right: 0,
  },
  redBar: {
    backgroundColor: 'rgba(239, 68, 68, 0.55)',
  },
  greenBar: {
    backgroundColor: 'rgba(16, 185, 129, 0.50)',
  },
  blueBar: {
    backgroundColor: 'rgba(59, 130, 246, 0.55)',
  },
});