import React, { useEffect, useState } from 'react';
import {
  Image,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';
import type { GuidedReference } from '../../../native';
import {
  BottomSheetModal,
  colors,
  PillControl,
  radii,
  spacing,
  typography,
} from '../../../shared';
import {
  describeReferenceAnalysisState,
  formatConfidencePercent,
} from '../guidanceCopy';

export type ReferenceLibraryModalProps = {
  visible: boolean;
  references: ReadonlyArray<GuidedReference>;
  activeReferenceId: string | null;
  sessionActive: boolean;
  isLoading: boolean;
  isImporting: boolean;
  preparingReferenceId: string | null;
  errorMessage: string | null;
  onClose: () => void;
  onImport: () => void;
  onSelect: (referenceId: string) => void;
  onPrepare: (referenceId: string) => void;
  onRename: (referenceId: string, title: string) => void;
  onDelete: (referenceId: string) => void;
};

export function ReferenceLibraryModal({
  visible,
  references,
  activeReferenceId,
  sessionActive,
  isLoading,
  isImporting,
  preparingReferenceId,
  errorMessage,
  onClose,
  onImport,
  onSelect,
  onPrepare,
  onRename,
  onDelete,
}: ReferenceLibraryModalProps): React.JSX.Element {
  const [editingId, setEditingId] = useState<string | null>(null);
  const [draftTitle, setDraftTitle] = useState('');

  useEffect(() => {
    if (!visible) {
      setEditingId(null);
      setDraftTitle('');
    }
  }, [visible]);

  const beginRename = (reference: GuidedReference) => {
    setEditingId(reference.id);
    setDraftTitle(reference.title);
  };

  const commitRename = (referenceId: string) => {
    const nextTitle = draftTitle.trim();
    if (!nextTitle) {
      return;
    }
    onRename(referenceId, nextTitle);
    setEditingId(null);
    setDraftTitle('');
  };

  const subtitle = `${references.length} ${
    references.length === 1 ? 'reference' : 'references'
  }${sessionActive ? ' • switching updates the live session' : ''}`;

  return (
    <BottomSheetModal
      visible={visible}
      testID="guided-reference-library-modal"
      title="Reference Library"
      subtitle={subtitle}
      onClose={onClose}
      closeTestID="guided-reference-library-close"
      headerRight={
        <PillControl
          testID="guided-reference-import-button"
          tone="accent"
          compact
          disabled={isImporting}
          label={isImporting ? 'Importing…' : 'Import Photo'}
          onPress={onImport}
          accessibilityLabel="Import reference photo from device gallery"
        />
      }>
      {errorMessage != null && errorMessage.length > 0 && (
        <View testID="guided-reference-error-banner" style={styles.errorBanner}>
          <Text style={styles.errorText}>{errorMessage}</Text>
        </View>
      )}

      {isLoading && references.length === 0 && (
        <Text testID="guided-reference-loading" style={styles.muted}>
          Loading saved references…
        </Text>
      )}

      {!isLoading && references.length === 0 && (
        <View testID="guided-reference-empty-state" style={styles.emptyCard}>
          <Text style={styles.emptyTitle}>No references yet</Text>
          <Text style={styles.muted}>
            Import a pose photo from your gallery. Shutterly keeps an immutable
            private copy and analyzes the pose entirely offline.
          </Text>
        </View>
      )}

      {references.map(reference => {
        const isActive = reference.id === activeReferenceId;
        const isReady = reference.analysisState === 'READY';
        const isBusy = preparingReferenceId === reference.id;
        const status = describeReferenceAnalysisState(reference.analysisState);
        const thumbnailUri = reference.thumbnailUri ?? reference.imageUri;
        const confidence = reference.signature?.confidence;
        const landmarkCount = reference.signature?.landmarkCount;
        const isEditing = editingId === reference.id;

        return (
          <View
            key={reference.id}
            testID={`guided-reference-card-${reference.id}`}
            style={[styles.card, isActive && styles.cardActive]}>
            <View style={styles.cardTop}>
              <View style={styles.thumbnailWrap}>
                {thumbnailUri ? (
                  <Image
                    testID={`guided-reference-thumbnail-${reference.id}`}
                    source={{ uri: thumbnailUri }}
                    resizeMode="cover"
                    style={styles.thumbnail}
                  />
                ) : (
                  <View style={styles.thumbnailPlaceholder} />
                )}
              </View>
              <View style={styles.metaWrap}>
                <Text
                  testID={`guided-reference-title-${reference.id}`}
                  numberOfLines={2}
                  style={styles.cardTitle}>
                  {reference.title}
                </Text>
                <View style={styles.statusRow}>
                  <PillControl
                    testID={`guided-reference-status-${reference.id}`}
                    compact
                    tone={status.tone}
                    label={status.label}
                  />
                  {isActive && (
                    <PillControl
                      testID={`guided-reference-active-badge-${reference.id}`}
                      compact
                      tone="accent"
                      selected
                      label="ACTIVE"
                    />
                  )}
                </View>
                <Text style={styles.metaText}>
                  {reference.widthPx}×{reference.heightPx}
                  {confidence != null
                    ? ` • ${formatConfidencePercent(confidence)} pose confidence`
                    : ''}
                  {landmarkCount != null && landmarkCount > 0
                    ? ` • ${landmarkCount} landmarks`
                    : ''}
                </Text>
                {reference.tags.length > 0 && (
                  <Text style={styles.metaText}>
                    {reference.tags.map(tag => `#${tag}`).join('  ')}
                  </Text>
                )}
              </View>
            </View>

            {isEditing && (
              <View style={styles.renameRow}>
                <TextInput
                  testID={`guided-reference-rename-input-${reference.id}`}
                  value={draftTitle}
                  onChangeText={setDraftTitle}
                  placeholder="Reference title"
                  placeholderTextColor={colors.textMuted}
                  style={styles.renameInput}
                  autoFocus
                />
                <PillControl
                  testID={`guided-reference-rename-save-${reference.id}`}
                  compact
                  tone="accent"
                  selected
                  disabled={draftTitle.trim().length === 0}
                  label="Save"
                  onPress={() => {
                    commitRename(reference.id);
                  }}
                />
                <PillControl
                  testID={`guided-reference-rename-cancel-${reference.id}`}
                  compact
                  label="Cancel"
                  onPress={() => {
                    setEditingId(null);
                    setDraftTitle('');
                  }}
                />
              </View>
            )}

            <View style={styles.actionRow}>
              {isReady ? (
                <PillControl
                  testID={`guided-reference-select-${reference.id}`}
                  compact
                  selected={isActive}
                  tone="accent"
                  label={isActive ? 'In Use' : 'Use Reference'}
                  onPress={() => {
                    onSelect(reference.id);
                  }}
                  accessibilityLabel={
                    isActive
                      ? `${reference.title} is active`
                      : `Use ${reference.title} for guided shooting`
                  }
                />
              ) : (
                <PillControl
                  testID={`guided-reference-prepare-${reference.id}`}
                  compact
                  tone="accent"
                  disabled={isBusy}
                  label={
                    isBusy
                      ? 'Analyzing…'
                      : reference.analysisState === 'PENDING'
                        ? 'Analyze Pose'
                        : 'Retry Analysis'
                  }
                  onPress={() => {
                    onPrepare(reference.id);
                  }}
                  accessibilityLabel={`Analyze pose for ${reference.title}`}
                />
              )}
              <PillControl
                testID={`guided-reference-rename-${reference.id}`}
                compact
                label="Rename"
                onPress={() => {
                  beginRename(reference);
                }}
                accessibilityLabel={`Rename ${reference.title}`}
              />
              <PillControl
                testID={`guided-reference-delete-${reference.id}`}
                compact
                tone="danger"
                label="Delete"
                onPress={() => {
                  onDelete(reference.id);
                }}
                accessibilityLabel={`Delete ${reference.title}`}
              />
            </View>
          </View>
        );
      })}
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  errorBanner: {
    backgroundColor: colors.dangerScrim,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.danger,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
  },
  errorText: {
    ...typography.caption,
    color: colors.danger,
  },
  muted: {
    ...typography.caption,
    color: colors.textSecondary,
  },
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
  card: {
    backgroundColor: colors.surfaceElevated,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
    padding: spacing.md,
    gap: spacing.sm,
  },
  cardActive: {
    borderColor: colors.accent,
  },
  cardTop: {
    flexDirection: 'row',
    gap: spacing.md,
  },
  thumbnailWrap: {
    width: 64,
    height: 64,
    borderRadius: radii.sm,
    overflow: 'hidden',
    backgroundColor: colors.surfaceMuted,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
  },
  thumbnail: {
    width: '100%',
    height: '100%',
  },
  thumbnailPlaceholder: {
    flex: 1,
    backgroundColor: colors.surfaceMuted,
  },
  metaWrap: {
    flex: 1,
    gap: spacing.xs,
  },
  cardTitle: {
    ...typography.subtitle,
    color: colors.textPrimary,
  },
  statusRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
  },
  metaText: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  renameRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
  renameInput: {
    flex: 1,
    minHeight: 36,
    borderRadius: radii.sm,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    backgroundColor: colors.surfaceMuted,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    ...typography.body,
    color: colors.textPrimary,
  },
  actionRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
  },
});
