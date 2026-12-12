import React from 'react';
import { ScrollView, StyleSheet, Text, View } from 'react-native';
import type {
  CameraWhiteBalanceMode,
  ProControlState,
  ProControlsPatch,
  ProTelemetryEvent,
} from '../../../native';
import {
  colors,
  formatExposureEv,
  formatFocusDiopters,
  formatKelvin,
  formatShutterSpeedNs,
  LockIcon,
  PillControl,
  PrecisionSlider,
  radii,
  spacing,
  typography,
  zIndex,
} from '../../../shared';
import {
  buildIsoStops,
  buildShutterStopsNs,
  findClosestStopIndex,
  formatWhiteBalanceChipLabel,
} from '../proDials';
import type {
  ActiveCameraCapabilities,
  ExposureDisplayState,
  ManualLensOption,
  ProDialKind,
} from '../types';

export type ProControlsBarProps = {
  bottomInset?: number;
  capabilities: ActiveCameraCapabilities;
  proControlState: ProControlState;
  proTelemetry: ProTelemetryEvent | null;
  exposure: ExposureDisplayState;
  activeDial: ProDialKind | null;
  manualLensOptions: ManualLensOption[];
  activeManualLensId: string | null;
  disabled?: boolean;
  onSelectDial: (dial: ProDialKind | null) => void;
  onUpdateProControls: (patch: ProControlsPatch, isFinal?: boolean) => void;
  onResetProControls: () => void;
  onToggleAfLock: () => void;
  onToggleAeLock: () => void;
  onChangeExposureIndex: (index: number, isFinal: boolean) => void;
  onSelectManualLens: (option: ManualLensOption) => void;
};

/**
 * Pro manual control bar, live telemetry readout strip, and expandable precision dial/slider
 * drawer positioned above `BottomCaptureDock` in Pro mode.
 */
export function ProControlsBar({
  bottomInset = 0,
  capabilities,
  proControlState,
  proTelemetry,
  exposure,
  activeDial,
  manualLensOptions,
  activeManualLensId,
  disabled = false,
  onSelectDial,
  onUpdateProControls,
  onResetProControls,
  onToggleAfLock,
  onToggleAeLock,
  onChangeExposureIndex,
  onSelectManualLens,
}: ProControlsBarProps): React.JSX.Element {
  const toggleDial = (dial: ProDialKind) => {
    onSelectDial(activeDial === dial ? null : dial);
  };

  const liveIso =
    proControlState.isoMode === 'MANUAL'
      ? proControlState.manualIso
      : proTelemetry?.iso;
  const liveShutterNs =
    proControlState.shutterMode === 'MANUAL'
      ? proControlState.manualShutterSpeedNs
      : proTelemetry?.shutterSpeedNs;
  const liveFocusDiopters =
    proControlState.focusMode === 'MANUAL'
      ? proControlState.manualFocusDistanceDiopters
      : proTelemetry?.focusDistanceDiopters;
  const liveKelvin =
    proControlState.wbMode === 'MANUAL'
      ? proControlState.colorTemperatureKelvin
      : proTelemetry?.colorTemperature;

  const isManualExposureActive =
    proControlState.isoMode === 'MANUAL' ||
    proControlState.shutterMode === 'MANUAL';

  const hasAnyManualOverride =
    proControlState.isoMode === 'MANUAL' ||
    proControlState.shutterMode === 'MANUAL' ||
    proControlState.focusMode === 'MANUAL' ||
    proControlState.wbMode !== 'AUTO' ||
    proControlState.afLocked ||
    proControlState.aeLocked ||
    exposure.exposureCompensationIndex !== 0;

  const activeLensChip =
    manualLensOptions.find(opt => opt.id === activeManualLensId)?.label ??
    `${capabilities.lensFacing === 'FRONT' ? 'Front' : '1×'}`;

  return (
    <View
      testID="pro-controls-bar"
      pointerEvents="box-none"
      style={[styles.root, { bottom: Math.max(bottomInset, spacing.md) + 188 }]}>
      {/* Precision Dial / Slider Drawer */}
      {activeDial != null && (
        <View testID={`pro-dial-drawer-${activeDial.toLowerCase()}`} style={styles.drawer}>
          {activeDial === 'ISO' && (
            <IsoDialDrawer
              capabilities={capabilities}
              proControlState={proControlState}
              liveIso={liveIso}
              disabled={disabled}
              onUpdateProControls={onUpdateProControls}
            />
          )}
          {activeDial === 'SHUTTER' && (
            <ShutterDialDrawer
              capabilities={capabilities}
              proControlState={proControlState}
              liveShutterNs={liveShutterNs}
              disabled={disabled}
              onUpdateProControls={onUpdateProControls}
            />
          )}
          {activeDial === 'FOCUS' && (
            <FocusDialDrawer
              capabilities={capabilities}
              proControlState={proControlState}
              liveFocusDiopters={liveFocusDiopters}
              disabled={disabled}
              onUpdateProControls={onUpdateProControls}
            />
          )}
          {activeDial === 'WB' && (
            <WhiteBalanceDialDrawer
              capabilities={capabilities}
              proControlState={proControlState}
              liveKelvin={liveKelvin}
              disabled={disabled}
              onUpdateProControls={onUpdateProControls}
            />
          )}
          {activeDial === 'EV' && (
            <EvDialDrawer
              exposure={exposure}
              isManualExposureActive={isManualExposureActive}
              disabled={disabled}
              onChangeExposureIndex={onChangeExposureIndex}
            />
          )}
          {activeDial === 'LENS' && (
            <LensDialDrawer
              options={manualLensOptions}
              activeLensId={activeManualLensId}
              disabled={disabled}
              onSelectManualLens={onSelectManualLens}
            />
          )}
        </View>
      )}

      {/* Live Telemetry Readout Strip */}
      <View testID="pro-telemetry-strip" style={styles.telemetryStrip}>
        <Text style={styles.telemetryItem}>
          {liveIso != null ? `ISO ${liveIso}` : 'ISO --'}
        </Text>
        <Text style={styles.telemetryItem}>
          {liveShutterNs != null ? formatShutterSpeedNs(liveShutterNs) : 'S --'}
        </Text>
        <Text style={styles.telemetryItem}>
          {proTelemetry?.activeApertureFNumber != null
            ? `f/${proTelemetry.activeApertureFNumber.toFixed(1)}`
            : 'f/--'}
        </Text>
        <Text style={styles.telemetryItem}>
          {proTelemetry?.activeFocalLengthMm != null
            ? `${proTelemetry.activeFocalLengthMm.toFixed(1)}mm`
            : ''}
        </Text>
        <Text style={styles.telemetryItem}>
          {liveKelvin != null ? formatKelvin(liveKelvin) : 'AWB'}
        </Text>
      </View>

      {/* Scrollable Manual Control Chips */}
      <ScrollView
        horizontal
        showsHorizontalScrollIndicator={false}
        contentContainerStyle={styles.chipsRow}>
        {capabilities.supportsManualSensor && (
          <PillControl
            testID="pro-chip-iso"
            compact
            disabled={disabled}
            selected={
              activeDial === 'ISO' || proControlState.isoMode === 'MANUAL'
            }
            tone={proControlState.isoMode === 'MANUAL' ? 'accent' : 'default'}
            label={
              proControlState.isoMode === 'MANUAL' && proControlState.manualIso != null
                ? `ISO ${proControlState.manualIso}`
                : 'ISO A'
            }
            onPress={() => {
              toggleDial('ISO');
            }}
            accessibilityLabel="Manual ISO control"
          />
        )}

        {capabilities.supportsManualSensor && (
          <PillControl
            testID="pro-chip-shutter"
            compact
            disabled={disabled}
            selected={
              activeDial === 'SHUTTER' ||
              proControlState.shutterMode === 'MANUAL'
            }
            tone={proControlState.shutterMode === 'MANUAL' ? 'accent' : 'default'}
            label={
              proControlState.shutterMode === 'MANUAL' &&
              proControlState.manualShutterSpeedNs != null
                ? formatShutterSpeedNs(proControlState.manualShutterSpeedNs)
                : 'S AUTO'
            }
            onPress={() => {
              toggleDial('SHUTTER');
            }}
            accessibilityLabel="Manual shutter speed control"
          />
        )}

        <PillControl
          testID="pro-chip-focus"
          compact
          disabled={disabled || !capabilities.supportsManualFocus}
          selected={
            activeDial === 'FOCUS' ||
            (capabilities.supportsManualFocus &&
              proControlState.focusMode === 'MANUAL')
          }
          tone={proControlState.focusMode === 'MANUAL' ? 'accent' : 'default'}
          label={
            capabilities.isFixedFocus
              ? 'MF FF'
              : proControlState.focusMode === 'MANUAL'
                ? `MF ${formatFocusDiopters(proControlState.manualFocusDistanceDiopters)}`
                : 'AF'
          }
          onPress={() => {
            toggleDial('FOCUS');
          }}
          accessibilityLabel={
            capabilities.isFixedFocus
              ? 'Manual focus unavailable on fixed-focus lens'
              : 'Manual focus control'
          }
        />

        <PillControl
          testID="pro-chip-wb"
          compact
          disabled={disabled}
          selected={activeDial === 'WB' || proControlState.wbMode !== 'AUTO'}
          tone={proControlState.wbMode !== 'AUTO' ? 'accent' : 'default'}
          label={
            proControlState.wbMode === 'MANUAL'
              ? formatKelvin(proControlState.colorTemperatureKelvin)
              : formatWhiteBalanceChipLabel(proControlState.wbMode)
          }
          onPress={() => {
            toggleDial('WB');
          }}
          accessibilityLabel="White balance control"
        />

        {exposure.isSupported && (
          <PillControl
            testID="pro-chip-ev"
            compact
            disabled={disabled || isManualExposureActive}
            selected={
              activeDial === 'EV' ||
              (!isManualExposureActive && exposure.exposureCompensationIndex !== 0)
            }
            label={
              isManualExposureActive
                ? 'EV MAN'
                : formatExposureEv(exposure.exposureCompensationEv)
            }
            onPress={() => {
              toggleDial('EV');
            }}
            accessibilityLabel="Exposure compensation control"
          />
        )}

        <PillControl
          testID="pro-chip-afl"
          compact
          disabled={disabled || !capabilities.supportsAfLock}
          selected={proControlState.afLocked}
          tone={proControlState.afLocked ? 'accent' : 'default'}
          leftSlot={<LockIcon locked={proControlState.afLocked} />}
          label="AF-L"
          onPress={onToggleAfLock}
          accessibilityLabel="Toggle autofocus lock"
        />

        <PillControl
          testID="pro-chip-ael"
          compact
          disabled={disabled || !capabilities.supportsAeLock}
          selected={proControlState.aeLocked}
          tone={proControlState.aeLocked ? 'accent' : 'default'}
          leftSlot={<LockIcon locked={proControlState.aeLocked} />}
          label="AE-L"
          onPress={onToggleAeLock}
          accessibilityLabel="Toggle auto exposure lock"
        />

        <PillControl
          testID="pro-chip-lens"
          compact
          disabled={disabled}
          selected={activeDial === 'LENS'}
          label={`LENS ${activeLensChip}`}
          onPress={() => {
            toggleDial('LENS');
          }}
          accessibilityLabel="Manual lens selector"
        />

        {hasAnyManualOverride && (
          <PillControl
            testID="pro-chip-reset"
            compact
            disabled={disabled}
            tone="danger"
            label="AUTO"
            onPress={() => {
              onResetProControls();
              if (exposure.exposureCompensationIndex !== 0) {
                onChangeExposureIndex(0, true);
              }
            }}
            accessibilityLabel="Reset all Pro manual controls to auto"
          />
        )}
      </ScrollView>
    </View>
  );
}

function IsoDialDrawer({
  capabilities,
  proControlState,
  liveIso,
  disabled,
  onUpdateProControls,
}: {
  capabilities: ActiveCameraCapabilities;
  proControlState: ProControlState;
  liveIso: number | undefined;
  disabled: boolean;
  onUpdateProControls: (patch: ProControlsPatch, isFinal?: boolean) => void;
}): React.JSX.Element {
  const stops = buildIsoStops(capabilities.isoRange);
  const currentIso = proControlState.manualIso ?? liveIso ?? stops[0] ?? 100;
  const currentIndex = findClosestStopIndex(stops, currentIso);
  const quickPicks = [100, 200, 400, 800, 1600, 3200].filter(v =>
    stops.includes(v),
  );

  return (
    <View style={styles.drawerInner}>
      <View style={styles.drawerHeader}>
        <Text style={styles.drawerTitle}>ISO Sensitivity</Text>
        <PillControl
          testID="pro-iso-auto-toggle"
          compact
          disabled={disabled}
          selected={proControlState.isoMode === 'AUTO'}
          label={proControlState.isoMode === 'AUTO' ? 'AUTO ON' : 'SET AUTO'}
          onPress={() => {
            onUpdateProControls({
              isoMode: proControlState.isoMode === 'AUTO' ? 'MANUAL' : 'AUTO',
              ...(proControlState.isoMode === 'AUTO'
                ? { manualIso: currentIso }
                : {}),
            });
          }}
        />
      </View>

      <PrecisionSlider
        testID="pro-iso-slider"
        min={0}
        max={Math.max(0, stops.length - 1)}
        step={1}
        value={currentIndex}
        disabled={disabled}
        valueLabel={
          proControlState.isoMode === 'MANUAL'
            ? `ISO ${currentIso}`
            : `AUTO (${currentIso})`
        }
        leftLabel={`${stops[0] ?? 25}`}
        rightLabel={`${stops[stops.length - 1] ?? 3200}`}
        onChange={(idx, isFinal) => {
          const targetIso = stops[Math.round(idx)] ?? currentIso;
          onUpdateProControls(
            { isoMode: 'MANUAL', manualIso: targetIso },
            isFinal,
          );
        }}
      />

      {quickPicks.length > 0 && (
        <View style={styles.quickRow}>
          {quickPicks.map(iso => (
            <PillControl
              key={iso}
              testID={`pro-iso-quick-${iso}`}
              compact
              disabled={disabled}
              selected={
                proControlState.isoMode === 'MANUAL' &&
                proControlState.manualIso === iso
              }
              label={`${iso}`}
              onPress={() => {
                onUpdateProControls({ isoMode: 'MANUAL', manualIso: iso });
              }}
            />
          ))}
        </View>
      )}
    </View>
  );
}

function ShutterDialDrawer({
  capabilities,
  proControlState,
  liveShutterNs,
  disabled,
  onUpdateProControls,
}: {
  capabilities: ActiveCameraCapabilities;
  proControlState: ProControlState;
  liveShutterNs: number | undefined;
  disabled: boolean;
  onUpdateProControls: (patch: ProControlsPatch, isFinal?: boolean) => void;
}): React.JSX.Element {
  const stops = buildShutterStopsNs(capabilities.exposureTimeRangeNs);
  const currentNs =
    proControlState.manualShutterSpeedNs ??
    liveShutterNs ??
    stops[Math.floor(stops.length / 2)] ??
    16_666_667;
  const currentIndex = findClosestStopIndex(stops, currentNs);

  const quickIndices = Array.from(
    new Set([
      0,
      Math.floor(stops.length * 0.35),
      Math.floor(stops.length * 0.65),
      Math.max(0, stops.length - 1),
    ]),
  );

  return (
    <View style={styles.drawerInner}>
      <View style={styles.drawerHeader}>
        <Text style={styles.drawerTitle}>Shutter Speed</Text>
        <PillControl
          testID="pro-shutter-auto-toggle"
          compact
          disabled={disabled}
          selected={proControlState.shutterMode === 'AUTO'}
          label={proControlState.shutterMode === 'AUTO' ? 'AUTO ON' : 'SET AUTO'}
          onPress={() => {
            onUpdateProControls({
              shutterMode:
                proControlState.shutterMode === 'AUTO' ? 'MANUAL' : 'AUTO',
              ...(proControlState.shutterMode === 'AUTO'
                ? { manualShutterSpeedNs: currentNs }
                : {}),
            });
          }}
        />
      </View>

      <PrecisionSlider
        testID="pro-shutter-slider"
        min={0}
        max={Math.max(0, stops.length - 1)}
        step={1}
        value={currentIndex}
        disabled={disabled}
        valueLabel={formatShutterSpeedNs(currentNs)}
        leftLabel={formatShutterSpeedNs(stops[0])}
        rightLabel={formatShutterSpeedNs(stops[stops.length - 1])}
        onChange={(idx, isFinal) => {
          const targetNs = stops[Math.round(idx)] ?? currentNs;
          onUpdateProControls(
            { shutterMode: 'MANUAL', manualShutterSpeedNs: targetNs },
            isFinal,
          );
        }}
      />

      <View style={styles.quickRow}>
        {quickIndices.map(idx => {
          const ns = stops[idx];
          if (ns == null) return null;
          return (
            <PillControl
              key={ns}
              testID={`pro-shutter-quick-${idx}`}
              compact
              disabled={disabled}
              selected={
                proControlState.shutterMode === 'MANUAL' &&
                proControlState.manualShutterSpeedNs === ns
              }
              label={formatShutterSpeedNs(ns)}
              onPress={() => {
                onUpdateProControls({
                  shutterMode: 'MANUAL',
                  manualShutterSpeedNs: ns,
                });
              }}
            />
          );
        })}
      </View>
    </View>
  );
}

function FocusDialDrawer({
  capabilities,
  proControlState,
  liveFocusDiopters,
  disabled,
  onUpdateProControls,
}: {
  capabilities: ActiveCameraCapabilities;
  proControlState: ProControlState;
  liveFocusDiopters: number | undefined;
  disabled: boolean;
  onUpdateProControls: (patch: ProControlsPatch, isFinal?: boolean) => void;
}): React.JSX.Element {
  const maxDiopters = capabilities.minimumFocusDistanceDiopters ?? 0;
  const currentDiopters =
    proControlState.manualFocusDistanceDiopters ?? liveFocusDiopters ?? 0;

  return (
    <View style={styles.drawerInner}>
      <View style={styles.drawerHeader}>
        <Text style={styles.drawerTitle}>Focus Distance</Text>
        <PillControl
          testID="pro-focus-auto-toggle"
          compact
          disabled={disabled || !capabilities.supportsManualFocus}
          selected={proControlState.focusMode === 'AUTO'}
          label={proControlState.focusMode === 'AUTO' ? 'AF ACTIVE' : 'SWITCH AF'}
          onPress={() => {
            onUpdateProControls({
              focusMode: proControlState.focusMode === 'AUTO' ? 'MANUAL' : 'AUTO',
              ...(proControlState.focusMode === 'AUTO'
                ? { manualFocusDistanceDiopters: currentDiopters }
                : {}),
            });
          }}
        />
      </View>

      {!capabilities.supportsManualFocus ? (
        <Text testID="pro-focus-fixed-notice" style={styles.noticeText}>
          Fixed-focus lens active — manual focus disabled.
        </Text>
      ) : (
        <>
          <PrecisionSlider
            testID="pro-focus-slider"
            min={0}
            max={maxDiopters}
            step={0.1}
            value={currentDiopters}
            disabled={disabled}
            valueLabel={formatFocusDiopters(currentDiopters)}
            leftLabel="∞ (0.0 D)"
            rightLabel={`Macro (${maxDiopters.toFixed(1)} D)`}
            onChange={(val, isFinal) => {
              onUpdateProControls(
                {
                  focusMode: 'MANUAL',
                  manualFocusDistanceDiopters: Math.round(val * 10) / 10,
                },
                isFinal,
              );
            }}
          />
          <View style={styles.quickRow}>
            <PillControl
              testID="pro-focus-infinity"
              compact
              disabled={disabled}
              label="∞"
              onPress={() => {
                onUpdateProControls({
                  focusMode: 'MANUAL',
                  manualFocusDistanceDiopters: 0,
                });
              }}
            />
            {capabilities.hyperfocalDistanceDiopters != null &&
              capabilities.hyperfocalDistanceDiopters > 0 && (
                <PillControl
                  testID="pro-focus-hyperfocal"
                  compact
                  disabled={disabled}
                  label={`Hyperfocal (${capabilities.hyperfocalDistanceDiopters.toFixed(1)}D)`}
                  onPress={() => {
                    onUpdateProControls({
                      focusMode: 'MANUAL',
                      manualFocusDistanceDiopters:
                        capabilities.hyperfocalDistanceDiopters,
                    });
                  }}
                />
              )}
          </View>
        </>
      )}
    </View>
  );
}

function WhiteBalanceDialDrawer({
  capabilities,
  proControlState,
  liveKelvin,
  disabled,
  onUpdateProControls,
}: {
  capabilities: ActiveCameraCapabilities;
  proControlState: ProControlState;
  liveKelvin: number | undefined;
  disabled: boolean;
  onUpdateProControls: (patch: ProControlsPatch, isFinal?: boolean) => void;
}): React.JSX.Element {
  const kelvinRange = capabilities.colorTemperatureRange ?? {
    min: 2000,
    max: 10000,
  };
  const currentKelvin =
    proControlState.colorTemperatureKelvin ?? liveKelvin ?? 5500;
  const presets: CameraWhiteBalanceMode[] = [...capabilities.awbModes];

  return (
    <View style={styles.drawerInner}>
      <View style={styles.drawerHeader}>
        <Text style={styles.drawerTitle}>White Balance</Text>
        <Text style={styles.drawerValue}>{formatKelvin(currentKelvin)}</Text>
      </View>

      <ScrollView
        horizontal
        showsHorizontalScrollIndicator={false}
        contentContainerStyle={styles.quickRow}>
        {presets.map(mode => (
          <PillControl
            key={mode}
            testID={`pro-wb-preset-${mode.toLowerCase()}`}
            compact
            disabled={disabled}
            selected={proControlState.wbMode === mode}
            label={formatWhiteBalanceChipLabel(mode)}
            onPress={() => {
              onUpdateProControls({ wbMode: mode });
            }}
          />
        ))}
        {capabilities.supportsManualWhiteBalance && (
          <PillControl
            testID="pro-wb-preset-manual"
            compact
            disabled={disabled}
            selected={proControlState.wbMode === 'MANUAL'}
            label="Kelvin"
            onPress={() => {
              onUpdateProControls({
                wbMode: 'MANUAL',
                colorTemperatureKelvin: currentKelvin,
              });
            }}
          />
        )}
      </ScrollView>

      {capabilities.supportsManualWhiteBalance && (
        <PrecisionSlider
          testID="pro-wb-kelvin-slider"
          min={kelvinRange.min}
          max={kelvinRange.max}
          step={100}
          value={currentKelvin}
          disabled={disabled}
          valueLabel={formatKelvin(currentKelvin)}
          leftLabel={`${kelvinRange.min}K`}
          rightLabel={`${kelvinRange.max}K`}
          onChange={(val, isFinal) => {
            onUpdateProControls(
              { wbMode: 'MANUAL', colorTemperatureKelvin: Math.round(val) },
              isFinal,
            );
          }}
        />
      )}
    </View>
  );
}

function EvDialDrawer({
  exposure,
  isManualExposureActive,
  disabled,
  onChangeExposureIndex,
}: {
  exposure: ExposureDisplayState;
  isManualExposureActive: boolean;
  disabled: boolean;
  onChangeExposureIndex: (index: number, isFinal: boolean) => void;
}): React.JSX.Element {
  return (
    <View style={styles.drawerInner}>
      <View style={styles.drawerHeader}>
        <Text style={styles.drawerTitle}>Exposure Compensation</Text>
        <PillControl
          testID="pro-ev-reset"
          compact
          disabled={disabled || isManualExposureActive}
          label="0.0 EV"
          onPress={() => {
            onChangeExposureIndex(0, true);
          }}
        />
      </View>

      {isManualExposureActive ? (
        <Text style={styles.noticeText}>
          AE compensation overridden while ISO or Shutter is Manual.
        </Text>
      ) : (
        <PrecisionSlider
          testID="pro-ev-slider"
          min={exposure.minIndex}
          max={exposure.maxIndex}
          step={1}
          value={exposure.exposureCompensationIndex}
          disabled={disabled || !exposure.isSupported}
          valueLabel={formatExposureEv(exposure.exposureCompensationEv)}
          leftLabel={formatExposureEv(exposure.minIndex * exposure.stepEv)}
          rightLabel={formatExposureEv(exposure.maxIndex * exposure.stepEv)}
          onChange={(idx, isFinal) => {
            onChangeExposureIndex(Math.round(idx), isFinal);
          }}
        />
      )}
    </View>
  );
}

function LensDialDrawer({
  options,
  activeLensId,
  disabled,
  onSelectManualLens,
}: {
  options: ManualLensOption[];
  activeLensId: string | null;
  disabled: boolean;
  onSelectManualLens: (option: ManualLensOption) => void;
}): React.JSX.Element {
  return (
    <View style={styles.drawerInner}>
      <View style={styles.drawerHeader}>
        <Text style={styles.drawerTitle}>Optical & Physical Lens</Text>
      </View>
      <View style={styles.quickRow}>
        {options.map(option => (
          <PillControl
            key={option.id}
            testID={`pro-lens-option-${option.id}`}
            compact
            disabled={disabled}
            selected={activeLensId === option.id}
            label={`${option.label}${option.subtitle ? ` ${option.subtitle}` : ''}${option.isFixedFocus ? ' (FF)' : ''}`}
            onPress={() => {
              onSelectManualLens(option);
            }}
          />
        ))}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  root: {
    position: 'absolute',
    left: spacing.md,
    right: spacing.md,
    bottom: 204,
    gap: spacing.xs,
    zIndex: zIndex.hud,
  },
  drawer: {
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    padding: spacing.md,
  },
  drawerInner: {
    gap: spacing.sm,
  },
  drawerHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
  },
  drawerTitle: {
    ...typography.label,
    color: colors.textPrimary,
  },
  drawerValue: {
    ...typography.monoChip,
    color: colors.accentBright,
  },
  quickRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
  },
  noticeText: {
    ...typography.caption,
    color: colors.warning,
  },
  telemetryStrip: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.md,
    backgroundColor: colors.scrim,
    borderRadius: radii.pill,
    paddingHorizontal: spacing.md,
    paddingVertical: 4,
    alignSelf: 'center',
  },
  telemetryItem: {
    ...typography.caption,
    color: colors.textPrimary,
    fontVariant: ['tabular-nums'],
    fontWeight: '600',
  },
  chipsRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.xs,
  },
});