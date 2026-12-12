import React, { useState } from 'react';
import { StyleSheet, Text, TextInput, View } from 'react-native';
import type { ProShootingPreset } from '../../../native';
import {
  BottomSheetModal,
  colors,
  formatShutterSpeedNs,
  PillControl,
  radii,
  spacing,
  typography,
} from '../../../shared';

export type ProPresetsModalProps = {
  visible: boolean;
  onClose: () => void;
  presets: ProShootingPreset[];
  onSaveCurrentPreset: (name: string) => Promise<void>;
  onApplyPreset: (presetId: string) => Promise<void>;
  onRenamePreset: (presetId: string, newName: string) => Promise<void>;
  onDeletePreset: (presetId: string) => Promise<void>;
};

/**
 * Custom shooting presets drawer backed by `ProPresetsStore` (`DataStore` JSON persistence).
 */
export function ProPresetsModal({
  visible,
  onClose,
  presets,
  onSaveCurrentPreset,
  onApplyPreset,
  onRenamePreset,
  onDeletePreset,
}: ProPresetsModalProps): React.JSX.Element {
  const [newPresetName, setNewPresetName] = useState('');
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editingName, setEditingName] = useState('');

  const handleSaveNew = async () => {
    const trimmed = newPresetName.trim();
    if (!trimmed) {
      return;
    }
    await onSaveCurrentPreset(trimmed);
    setNewPresetName('');
  };

  const startRename = (preset: ProShootingPreset) => {
    setEditingId(preset.id);
    setEditingName(preset.name);
  };

  const commitRename = async () => {
    if (!editingId) return;
    const trimmed = editingName.trim();
    if (trimmed) {
      await onRenamePreset(editingId, trimmed);
    }
    setEditingId(null);
    setEditingName('');
  };

  return (
    <BottomSheetModal
      visible={visible}
      testID="pro-presets-modal"
      closeTestID="close-pro-presets-button"
      title="Shooting Presets"
      subtitle="Save, apply, rename & delete Pro/Video setups"
      onClose={onClose}>
      {/* Save Current Setup */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Save Current Configuration</Text>
        <View style={styles.inputRow}>
          <TextInput
            testID="preset-name-input"
            style={styles.input}
            placeholder="Preset name (e.g. Night Street RAW)"
            placeholderTextColor={colors.textMuted}
            value={newPresetName}
            onChangeText={setNewPresetName}
            returnKeyType="done"
            onSubmitEditing={handleSaveNew}
            maxLength={40}
          />
          <PillControl
            testID="save-preset-button"
            tone="accent"
            selected
            disabled={newPresetName.trim().length === 0}
            label="Save"
            onPress={handleSaveNew}
          />
        </View>
      </View>

      {/* Saved Presets List */}
      {presets.length === 0 ? (
        <View testID="pro-presets-empty" style={styles.card}>
          <Text style={styles.emptyText}>
            No custom presets yet. Dial in your lens, format, exposure, or video
            profile and save a preset above.
          </Text>
        </View>
      ) : (
        presets.map(preset => {
          const isEditing = editingId === preset.id;
          const cam = preset.cameraSettings;
          const vid = preset.videoSettings;
          const isoSummary =
            cam.isoMode === 'MANUAL' && cam.manualIso != null
              ? `ISO ${cam.manualIso}`
              : 'ISO A';
          const shutterSummary =
            cam.shutterMode === 'MANUAL' && cam.manualShutterSpeedNs != null
              ? formatShutterSpeedNs(cam.manualShutterSpeedNs)
              : 'S Auto';

          return (
            <View
              key={preset.id}
              testID={`preset-card-${preset.id}`}
              style={styles.card}>
              {isEditing ? (
                <View style={styles.inputRow}>
                  <TextInput
                    testID={`preset-rename-input-${preset.id}`}
                    style={styles.input}
                    value={editingName}
                    onChangeText={setEditingName}
                    returnKeyType="done"
                    onSubmitEditing={commitRename}
                    maxLength={40}
                  />
                  <PillControl
                    testID={`preset-rename-save-${preset.id}`}
                    compact
                    tone="accent"
                    selected
                    label="OK"
                    onPress={commitRename}
                  />
                  <PillControl
                    compact
                    label="Cancel"
                    onPress={() => {
                      setEditingId(null);
                      setEditingName('');
                    }}
                  />
                </View>
              ) : (
                <View style={styles.presetHeader}>
                  <Text style={styles.presetName}>{preset.name}</Text>
                  <Text style={styles.presetMeta}>
                    {cam.captureFormat} • {cam.aspectRatio}
                  </Text>
                </View>
              )}

              <Text style={styles.presetDetails}>
                {`Cam ${cam.cameraId ?? 'Auto'} (${cam.lensFacing}) • ${cam.zoomRatio != null ? `${cam.zoomRatio.toFixed(1)}×` : '1.0×'} • ${isoSummary} • ${shutterSummary} • WB ${cam.wbMode}`}
              </Text>
              <Text style={styles.presetDetails}>
                {`Video: ${vid.resolution} ${vid.fps}fps • ${vid.codec} • ${vid.stabilizationMode} • ${vid.hdrMode}`}
              </Text>

              <View style={styles.actionsRow}>
                <PillControl
                  testID={`preset-apply-${preset.id}`}
                  compact
                  tone="accent"
                  selected
                  label="Apply"
                  onPress={async () => {
                    await onApplyPreset(preset.id);
                    onClose();
                  }}
                />
                <PillControl
                  testID={`preset-rename-${preset.id}`}
                  compact
                  label="Rename"
                  onPress={() => {
                    startRename(preset);
                  }}
                />
                <PillControl
                  testID={`preset-delete-${preset.id}`}
                  compact
                  tone="danger"
                  label="Delete"
                  onPress={() => {
                    onDeletePreset(preset.id);
                  }}
                />
              </View>
            </View>
          );
        })
      )}
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  card: {
    backgroundColor: colors.surfaceMuted,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.borderSubtle,
    padding: spacing.md,
    gap: spacing.sm,
  },
  cardTitle: {
    ...typography.subtitle,
    color: colors.textPrimary,
  },
  inputRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  input: {
    flex: 1,
    height: 38,
    backgroundColor: colors.surface,
    borderRadius: radii.sm,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    paddingHorizontal: spacing.sm,
    color: colors.textPrimary,
    ...typography.body,
  },
  emptyText: {
    ...typography.body,
    color: colors.textSecondary,
  },
  presetHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
  },
  presetName: {
    ...typography.subtitle,
    color: colors.textPrimary,
    flexShrink: 1,
  },
  presetMeta: {
    ...typography.monoChip,
    color: colors.accentBright,
  },
  presetDetails: {
    ...typography.caption,
    color: colors.textSecondary,
  },
  actionsRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    marginTop: spacing.xs,
  },
});