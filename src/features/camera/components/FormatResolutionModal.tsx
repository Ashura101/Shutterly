import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type {
  CameraAspectRatio,
  FocusPeakingColor,
  MonitoringConfigPatch,
  MonitoringStatus,
  StillCaptureConfig,
  StillCaptureConfigPatch,
  StillCaptureFormat,
  StillResolutionOption,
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
import type { ActiveCameraCapabilities } from '../types';

export type FormatResolutionModalProps = {
  visible: boolean;
  onClose: () => void;
  capabilities: ActiveCameraCapabilities;
  stillConfig: StillCaptureConfig;
  supportedResolutions: StillResolutionOption[];
  monitoringStatus: MonitoringStatus;
  onUpdateStillConfig: (patch: StillCaptureConfigPatch) => void;
  onUpdateMonitoringConfig: (patch: MonitoringConfigPatch) => void;
};

const FORMAT_OPTIONS: ReadonlyArray<{
  format: StillCaptureFormat;
  label: string;
  desc: string;
}> = [
  { format: 'JPEG', label: 'JPEG', desc: 'Standard compressed 8-bit' },
  { format: 'RAW', label: 'RAW (DNG)', desc: 'Unprocessed sensor DNG' },
  {
    format: 'JPEG_RAW',
    label: 'JPEG + RAW',
    desc: 'Paired JPEG & DNG capture',
  },
  { format: 'HEIF', label: 'HEIF', desc: 'High-efficiency 10-bit/8-bit' },
];

const ASPECT_OPTIONS: ReadonlyArray<CameraAspectRatio> = [
  '4:3',
  '16:9',
  '1:1',
  'full',
];

const PEAKING_COLORS: ReadonlyArray<FocusPeakingColor> = [
  'RED',
  'GREEN',
  'YELLOW',
  'CYAN',
  'BLUE',
  'WHITE',
];

/**
 * Format, resolution, and native monitoring fine-tuning bottom sheet for Pro Photo capture.
 */
export function FormatResolutionModal({
  visible,
  onClose,
  capabilities,
  stillConfig,
  supportedResolutions,
  monitoringStatus,
  onUpdateStillConfig,
  onUpdateMonitoringConfig,
}: FormatResolutionModalProps): React.JSX.Element {
  const isFormatSupported = (format: StillCaptureFormat): boolean => {
    if (format === 'RAW' || format === 'JPEG_RAW') {
      return capabilities.supportsRaw;
    }
    if (format === 'HEIF') {
      return capabilities.supportsHeif;
    }
    return true;
  };

  return (
    <BottomSheetModal
      visible={visible}
      testID="format-resolution-modal"
      closeTestID="close-format-resolution-button"
      title="Format & Monitoring"
      subtitle={`Camera ${capabilities.cameraId} • ${stillConfig.requiresFullResStillBinding ? 'Full-Res Still Pipeline' : 'Standard Pipeline'}`}
      onClose={onClose}>
      {/* Capture Format */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Still Capture Format</Text>
        <View style={styles.optionsWrap}>
          {FORMAT_OPTIONS.map(opt => {
            const supported = isFormatSupported(opt.format);
            const selected = stillConfig.format === opt.format;
            return (
              <PillControl
                key={opt.format}
                testID={`format-option-${opt.format.toLowerCase()}`}
                disabled={!supported}
                selected={selected}
                label={opt.label}
                onPress={() => {
                  onUpdateStillConfig({ format: opt.format });
                }}
                accessibilityLabel={`${opt.label} format`}
              />
            );
          })}
        </View>
        {!capabilities.supportsRaw && (
          <Text style={styles.hintText}>
            RAW / DNG is unsupported on the active lens.
          </Text>
        )}
        {!capabilities.supportsHeif && (
          <Text style={styles.hintText}>
            HEIF encoding is unavailable on this camera/device.
          </Text>
        )}

        <View style={styles.dividerRow}>
          <Text style={styles.rowLabel}>Full-Res Still Binding</Text>
          <PillControl
            testID="toggle-full-resolution-button"
            compact
            selected={stillConfig.fullResolution || stillConfig.proPhotoMode}
            disabled={stillConfig.proPhotoMode}
            label={
              stillConfig.proPhotoMode
                ? 'Active (Pro)'
                : stillConfig.fullResolution
                  ? 'On (Unbinds Video)'
                  : 'Auto'
            }
            onPress={() => {
              onUpdateStillConfig({
                fullResolution: !stillConfig.fullResolution,
              });
            }}
          />
        </View>
      </View>

      {/* Aspect Ratio & Resolution */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Aspect Ratio & Resolution</Text>
        <View style={styles.optionsWrap}>
          {ASPECT_OPTIONS.map(ratio => (
            <PillControl
              key={ratio}
              testID={`still-aspect-${ratio}`}
              compact
              selected={stillConfig.aspectRatio === ratio}
              label={ratio === 'full' ? 'FULL' : ratio}
              onPress={() => {
                onUpdateStillConfig({
                  aspectRatio: ratio,
                  clearTargetResolution: true,
                });
              }}
            />
          ))}
        </View>

        <View style={styles.optionsWrap}>
          <PillControl
            testID="still-resolution-auto"
            compact
            selected={stillConfig.targetResolution == null}
            label="Max Auto"
            onPress={() => {
              onUpdateStillConfig({ clearTargetResolution: true });
            }}
          />
          {supportedResolutions.slice(0, 8).map(res => {
            const isSelected =
              stillConfig.targetResolution?.width === res.width &&
              stillConfig.targetResolution?.height === res.height;
            return (
              <PillControl
                key={`${res.width}x${res.height}`}
                testID={`still-resolution-${res.width}x${res.height}`}
                compact
                selected={isSelected}
                label={`${res.width}×${res.height} (${res.megapixels.toFixed(1)}MP)`}
                onPress={() => {
                  onUpdateStillConfig({
                    targetResolution: {
                      width: res.width,
                      height: res.height,
                      megapixels: res.megapixels,
                    },
                  });
                }}
              />
            );
          })}
        </View>
      </View>

      {/* Monitoring Fine-Tuning */}
      <View style={styles.card}>
        <Text style={styles.cardTitle}>Native Monitoring Tools</Text>
        <View style={styles.optionsWrap}>
          <PillControl
            testID="monitoring-rgb-histogram-toggle"
            compact
            selected={
              monitoringStatus.histogramEnabled &&
              monitoringStatus.rgbHistogramEnabled
            }
            label="RGB Histogram"
            onPress={() => {
              onUpdateMonitoringConfig({
                histogramEnabled: true,
                rgbHistogramEnabled: !monitoringStatus.rgbHistogramEnabled,
              });
            }}
          />
          <PillControl
            testID="monitoring-peaking-toggle"
            compact
            disabled={capabilities.isFixedFocus}
            selected={monitoringStatus.focusPeakingActive}
            label={capabilities.isFixedFocus ? 'Peaking (Fixed)' : 'Focus Peaking'}
            onPress={() => {
              onUpdateMonitoringConfig({
                focusPeakingEnabled: !monitoringStatus.focusPeakingEnabled,
              });
            }}
          />
          <PillControl
            testID="monitoring-zebra-toggle"
            compact
            selected={monitoringStatus.zebraEnabled}
            label="Zebra Warnings"
            onPress={() => {
              onUpdateMonitoringConfig({
                zebraEnabled: !monitoringStatus.zebraEnabled,
              });
            }}
          />
        </View>

        {!capabilities.isFixedFocus && (
          <>
            <Text style={styles.subLabel}>Peaking Color</Text>
            <View style={styles.optionsWrap}>
              {PEAKING_COLORS.map(color => (
                <PillControl
                  key={color}
                  testID={`peaking-color-${color.toLowerCase()}`}
                  compact
                  selected={monitoringStatus.focusPeakingColor === color}
                  label={color}
                  onPress={() => {
                    onUpdateMonitoringConfig({
                      focusPeakingEnabled: true,
                      focusPeakingColor: color,
                    });
                  }}
                />
              ))}
            </View>
            <PrecisionSlider
              testID="peaking-sensitivity-slider"
              label="Peaking Sensitivity"
              min={0.1}
              max={1.0}
              step={0.05}
              value={monitoringStatus.focusPeakingSensitivity}
              valueLabel={`${Math.round(monitoringStatus.focusPeakingSensitivity * 100)}%`}
              leftLabel="Low"
              rightLabel="High"
              onChange={(val, isFinal) => {
                if (isFinal) {
                  onUpdateMonitoringConfig({
                    focusPeakingEnabled: true,
                    focusPeakingSensitivity: Math.round(val * 100) / 100,
                  });
                }
              }}
            />
          </>
        )}

        <PrecisionSlider
          testID="zebra-threshold-slider"
          label="Zebra Highlight Threshold"
          min={70}
          max={100}
          step={1}
          value={Math.round(monitoringStatus.zebraThreshold * 100)}
          valueLabel={`${Math.round(monitoringStatus.zebraThreshold * 100)}%`}
          leftLabel="70%"
          rightLabel="100%"
          onChange={(val, isFinal) => {
            if (isFinal) {
              onUpdateMonitoringConfig({
                zebraEnabled: true,
                zebraThreshold: Math.round(val) / 100,
              });
            }
          }}
        />
      </View>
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
  subLabel: {
    ...typography.label,
    color: colors.textSecondary,
    marginTop: spacing.xs,
  },
  optionsWrap: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
  },
  dividerRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginTop: spacing.xs,
  },
  rowLabel: {
    ...typography.label,
    color: colors.textSecondary,
  },
  hintText: {
    ...typography.caption,
    color: colors.textMuted,
  },
});