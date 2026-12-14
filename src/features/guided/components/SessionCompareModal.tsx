import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Image,
  PanResponder,
  StyleSheet,
  Text,
  View,
  type LayoutChangeEvent,
} from 'react-native';
import type {
  GuidedAttempt,
  GuidedReference,
  GuidedSession,
} from '../../../native';
import {
  BottomSheetModal,
  colors,
  PillControl,
  PrecisionSlider,
  radii,
  spacing,
  typography,
} from '../../../shared';
import { formatCompareSplitPercent } from '../guidedGeometry';
import { formatMatchScorePercent } from '../guidanceCopy';
import type { CompareViewMode } from '../types';

export type SessionCompareModalProps = {
  visible: boolean;
  reference: GuidedReference | null | undefined;
  references?: ReadonlyArray<GuidedReference>;
  session: GuidedSession | null;
  attempts: ReadonlyArray<GuidedAttempt>;
  onClose: () => void;
};

export function SessionCompareModal({
  visible,
  reference,
  references,
  session,
  attempts,
  onClose,
}: SessionCompareModalProps): React.JSX.Element {
  const [selectedIndex, setSelectedIndex] = useState(0);
  const [viewMode, setViewMode] = useState<CompareViewMode>('SPLIT');
  const [splitRatio, setSplitRatio] = useState(0.5);
  const [compareWidth, setCompareWidth] = useState(0);

  const compareWidthRef = useRef(compareWidth);
  compareWidthRef.current = compareWidth;

  useEffect(() => {
    if (visible) {
      setSelectedIndex(attempts.length > 0 ? attempts.length - 1 : 0);
    }
  }, [visible, attempts.length]);

  const safeIndex =
    attempts.length === 0 ? 0 : Math.min(selectedIndex, attempts.length - 1);
  const selectedAttempt = attempts[safeIndex];
  const attemptReferenceId = selectedAttempt?.referenceId;
  const attemptReference = attemptReferenceId
    ? references
      ? references.find(ref => ref.id === attemptReferenceId)
      : reference
    : reference;
  // Compare view needs the full-resolution reference, not the grid thumbnail.
  const referenceUri = attemptReference?.imageUri ?? attemptReference?.thumbnailUri;
  const grantXRef = useRef(0);
  const grantWidthRef = useRef(0);

  const splitPanResponder = useMemo(
    () =>
      PanResponder.create({
        onStartShouldSetPanResponder: () => true,
        onMoveShouldSetPanResponder: () => true,
        onPanResponderTerminationRequest: () => false,
        onShouldBlockNativeResponder: () => true,
        onPanResponderGrant: evt => {
          const width = compareWidthRef.current;
          const x = evt.nativeEvent.locationX;
          grantXRef.current = x;
          grantWidthRef.current = width;
          if (width > 0 && Number.isFinite(x)) {
            setSplitRatio(Math.min(0.95, Math.max(0.05, x / width)));
          }
        },
        onPanResponderMove: (_evt, gestureState) => {
          const width = grantWidthRef.current || compareWidthRef.current;
          if (width <= 0) {
            return;
          }
          const x = grantXRef.current + gestureState.dx;
          setSplitRatio(Math.min(0.95, Math.max(0.05, x / width)));
        },
      }),
    [],
  );

  const handleCompareLayout = (event: LayoutChangeEvent) => {
    const width = event.nativeEvent.layout.width;
    if (width > 0 && Math.abs(width - compareWidth) > 1) {
      setCompareWidth(width);
    }
  };

  const subtitle = `${attempts.length} ${
    attempts.length === 1 ? 'attempt' : 'attempts'
  }${session?.title ? ` • ${session.title}` : ''}`;

  const referenceImage = referenceUri ? (
    <Image
      testID="guided-compare-reference-image"
      source={{ uri: referenceUri }}
      resizeMode="cover"
      style={styles.compareImage}
    />
  ) : (
    <View style={styles.imagePlaceholder}>
      <Text style={styles.placeholderText}>No reference selected</Text>
    </View>
  );

  const attemptImage = selectedAttempt ? (
    <Image
      testID="guided-compare-attempt-image"
      source={{ uri: selectedAttempt.mediaUri }}
      resizeMode="cover"
      style={styles.compareImage}
    />
  ) : (
    <View style={styles.imagePlaceholder}>
      <Text style={styles.placeholderText}>No capture yet</Text>
    </View>
  );

  return (
    <BottomSheetModal
      visible={visible}
      testID="guided-compare-modal"
      title="Session Compare"
      subtitle={subtitle}
      onClose={onClose}
      closeTestID="guided-compare-close">
      {attempts.length === 0 ? (
        <View testID="guided-compare-empty" style={styles.emptyCard}>
          <Text style={styles.emptyTitle}>No guided captures yet</Text>
          <Text style={styles.muted}>
            Start a session, align with the reference overlay, and capture an
            attempt to compare side-by-side.
          </Text>
        </View>
      ) : (
        <>
          <View style={styles.selectorRow}>
            <PillControl
              testID="guided-compare-prev-button"
              compact
              label="‹ Prev"
              disabled={safeIndex <= 0}
              onPress={() => {
                setSelectedIndex(Math.max(0, safeIndex - 1));
              }}
              accessibilityLabel="Previous captured attempt"
            />
            <Text
              testID="guided-compare-attempt-label"
              style={styles.attemptLabel}>
              {`Attempt ${safeIndex + 1} of ${attempts.length}`}
            </Text>
            <PillControl
              testID="guided-compare-next-button"
              compact
              label="Next ›"
              disabled={safeIndex >= attempts.length - 1}
              onPress={() => {
                setSelectedIndex(Math.min(attempts.length - 1, safeIndex + 1));
              }}
              accessibilityLabel="Next captured attempt"
            />
          </View>

          <View style={styles.attemptMetaRow}>
            <PillControl
              testID="guided-compare-score-badge"
              compact
              tone="success"
              label={
                selectedAttempt?.matchScore != null
                  ? `Match ${formatMatchScorePercent(selectedAttempt.matchScore)}`
                  : 'Match —'
              }
            />
            <PillControl
              testID="guided-compare-capture-mode-badge"
              compact
              label={selectedAttempt?.autoCaptured ? 'Auto capture' : 'Manual'}
            />
            <PillControl
              testID="guided-compare-lens-badge"
              compact
              label={selectedAttempt?.lensFacing === 'FRONT' ? 'Front lens' : 'Rear lens'}
            />
          </View>

          <View style={styles.modeRow}>
            <PillControl
              testID="guided-compare-mode-split-button"
              compact
              tone="accent"
              selected={viewMode === 'SPLIT'}
              label="Split Compare"
              onPress={() => {
                setViewMode('SPLIT');
              }}
              accessibilityLabel="Split comparison mode"
            />
            <PillControl
              testID="guided-compare-mode-side-button"
              compact
              tone="accent"
              selected={viewMode === 'SIDE_BY_SIDE'}
              label="Side by Side"
              onPress={() => {
                setViewMode('SIDE_BY_SIDE');
              }}
              accessibilityLabel="Side-by-side comparison mode"
            />
          </View>

          {viewMode === 'SPLIT' ? (
            <>
              <View
                testID="guided-compare-split-view"
                onLayout={handleCompareLayout}
                style={styles.compareFrame}
                {...splitPanResponder.panHandlers}>
                {referenceImage}
                <View
                  testID="guided-compare-clip"
                  pointerEvents="none"
                  style={[
                    styles.splitClip,
                    { width: `${Math.round(splitRatio * 100)}%` },
                  ]}>
                  {selectedAttempt && compareWidth > 0 ? (
                    <Image
                      testID="guided-compare-attempt-image"
                      source={{ uri: selectedAttempt.mediaUri }}
                      resizeMode="cover"
                      style={[styles.compareImage, { width: compareWidth }]}
                    />
                  ) : (
                    attemptImage
                  )}
                </View>
                <View
                  pointerEvents="none"
                  style={[
                    styles.splitDivider,
                    { left: `${Math.round(splitRatio * 100)}%` },
                  ]}>
                  <View style={styles.splitHandle} />
                </View>
              </View>
              <PrecisionSlider
                testID="guided-compare-split-slider"
                label="Split Reveal"
                min={0.05}
                max={0.95}
                step={0.05}
                value={splitRatio}
                valueLabel={formatCompareSplitPercent(splitRatio)}
                leftLabel="Attempt"
                rightLabel="Reference"
                onChange={value => {
                  setSplitRatio(value);
                }}
              />
              <Text style={styles.muted}>
                Drag on the preview or adjust the slider to reveal the captured
                attempt over the reference.
              </Text>
            </>
          ) : (
            <View testID="guided-compare-side-view" style={styles.sideRow}>
              <View
                testID="guided-compare-reference-pane"
                style={styles.sidePane}>
                <Text style={styles.paneLabel}>REFERENCE</Text>
                <View style={styles.sideImageFrame}>{referenceImage}</View>
              </View>
              <View
                testID="guided-compare-attempt-pane"
                style={styles.sidePane}>
                <Text style={styles.paneLabel}>ATTEMPT</Text>
                <View style={styles.sideImageFrame}>{attemptImage}</View>
              </View>
            </View>
          )}
        </>
      )}
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  emptyCard: {
    backgroundColor: colors.surfaceElevated,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
    padding: spacing.lg,
    gap: spacing.sm,
  },
  emptyTitle: {
    ...typography.subtitle,
    color: colors.textPrimary,
  },
  muted: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  selectorRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
  },
  attemptLabel: {
    ...typography.label,
    color: colors.textPrimary,
  },
  attemptMetaRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
  },
  modeRow: {
    flexDirection: 'row',
    gap: spacing.xs,
  },
  compareFrame: {
    height: 300,
    borderRadius: radii.md,
    overflow: 'hidden',
    backgroundColor: colors.surfaceMuted,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
  },
  compareImage: {
    width: '100%',
    height: '100%',
  },
  splitClip: {
    position: 'absolute',
    top: 0,
    bottom: 0,
    left: 0,
    overflow: 'hidden',
  },
  splitDivider: {
    position: 'absolute',
    top: 0,
    bottom: 0,
    width: 2,
    marginLeft: -1,
    backgroundColor: colors.accentBright,
    alignItems: 'center',
    justifyContent: 'center',
  },
  splitHandle: {
    width: 22,
    height: 22,
    borderRadius: 11,
    backgroundColor: colors.accent,
    borderWidth: 2,
    borderColor: colors.textPrimary,
  },
  imagePlaceholder: {
    width: '100%',
    height: '100%',
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: colors.surfaceMuted,
  },
  placeholderText: {
    ...typography.caption,
    color: colors.textMuted,
  },
  sideRow: {
    flexDirection: 'row',
    gap: spacing.sm,
    height: 300,
  },
  sidePane: {
    flex: 1,
    gap: spacing.xs,
  },
  paneLabel: {
    ...typography.caption,
    color: colors.textSecondary,
    fontWeight: '700',
    letterSpacing: 0.5,
  },
  sideImageFrame: {
    flex: 1,
    borderRadius: radii.md,
    overflow: 'hidden',
    backgroundColor: colors.surfaceMuted,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
  },
});
