import React, { useMemo, useRef, useState } from 'react';
import {
  PanResponder,
  StyleSheet,
  Text,
  View,
  type GestureResponderEvent,
  type LayoutChangeEvent,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { CameraPreviewContainer } from '../../native';
import { colors, PillControl, radii, spacing, typography, zIndex } from '../../shared';
import {
  computePinchZoomRatio,
  computeTouchDistance,
  computeViewfinderFrame,
  mapTapToNormalizedPoint,
} from './cameraGeometry';
import { BottomCaptureDock } from './components/BottomCaptureDock';
import { DiagnosticsSettingsModal } from './components/DiagnosticsSettingsModal';
import { FormatResolutionModal } from './components/FormatResolutionModal';
import { LatestCaptureModal } from './components/LatestCaptureModal';
import { LiveHistogramOverlay } from './components/LiveHistogramOverlay';
import { PermissionFallbackView } from './components/PermissionFallbackView';
import { ProControlsBar } from './components/ProControlsBar';
import { ProPresetsModal } from './components/ProPresetsModal';
import { TopUtilityBar } from './components/TopUtilityBar';
import { VideoSettingsModal } from './components/VideoSettingsModal';
import { ViewfinderOverlays } from './components/ViewfinderOverlays';
import { useCameraController } from './useCameraController';

const TAP_MAX_SLOP_PX = 12;

export function CameraScreen(): React.JSX.Element {
  const safeAreaInsets = useSafeAreaInsets();
  const controller = useCameraController();

  const [diagnosticsVisible, setDiagnosticsVisible] = useState(false);
  const [latestCaptureVisible, setLatestCaptureVisible] = useState(false);
  const [formatSheetVisible, setFormatSheetVisible] = useState(false);
  const [presetsVisible, setPresetsVisible] = useState(false);
  const [videoSettingsVisible, setVideoSettingsVisible] = useState(false);
  const [containerSize, setContainerSize] = useState({ width: 0, height: 0 });

  const viewfinderFrame = useMemo(
    () =>
      computeViewfinderFrame(
        containerSize.width,
        containerSize.height,
        controller.aspectRatio,
      ),
    [containerSize.height, containerSize.width, controller.aspectRatio],
  );

  // Latest mutable refs for PanResponder callbacks
  const frameRef = useRef(viewfinderFrame);
  frameRef.current = viewfinderFrame;
  const zoomRatioRef = useRef(controller.zoomRatio);
  zoomRatioRef.current = controller.zoomRatio;
  const zoomRangeRef = useRef(controller.activeCapabilities.zoomRange);
  zoomRangeRef.current = controller.activeCapabilities.zoomRange;
  const pinchZoomHandlerRef = useRef(controller.handlePinchZoom);
  pinchZoomHandlerRef.current = controller.handlePinchZoom;
  const tapFocusHandlerRef = useRef(controller.handleTapToFocus);
  tapFocusHandlerRef.current = controller.handleTapToFocus;

  const gestureTrackerRef = useRef({
    startX: 0,
    startY: 0,
    moved: false,
    wasPinch: false,
    pinchActive: false,
    initialDistance: 0,
    initialZoom: 1,
  });

  const viewfinderPanResponder = useMemo(
    () =>
      PanResponder.create({
        onStartShouldSetPanResponder: () => true,
        onMoveShouldSetPanResponder: () => true,
        onPanResponderGrant: (evt: GestureResponderEvent) => {
          const touches = evt.nativeEvent.touches;
          const tracker = gestureTrackerRef.current;
          tracker.startX = evt.nativeEvent.locationX;
          tracker.startY = evt.nativeEvent.locationY;
          tracker.moved = false;
          tracker.wasPinch = false;
          tracker.pinchActive = false;

          if (touches && touches.length >= 2) {
            const dist = computeTouchDistance(
              touches[0].pageX,
              touches[0].pageY,
              touches[1].pageX,
              touches[1].pageY,
            );
            tracker.wasPinch = true;
            tracker.pinchActive = true;
            tracker.initialDistance = dist;
            tracker.initialZoom = zoomRatioRef.current;
          }
        },
        onPanResponderMove: (evt: GestureResponderEvent) => {
          const touches = evt.nativeEvent.touches;
          const tracker = gestureTrackerRef.current;

          if (touches && touches.length >= 2) {
            const dist = computeTouchDistance(
              touches[0].pageX,
              touches[0].pageY,
              touches[1].pageX,
              touches[1].pageY,
            );
            tracker.wasPinch = true;
            if (!tracker.pinchActive) {
              tracker.pinchActive = true;
              tracker.initialDistance = dist;
              tracker.initialZoom = zoomRatioRef.current;
              return;
            }
            const nextZoom = computePinchZoomRatio(
              tracker.initialZoom,
              tracker.initialDistance,
              dist,
              zoomRangeRef.current,
            );
            pinchZoomHandlerRef.current(nextZoom, false);
            return;
          }

          if (!tracker.moved) {
            const dx = evt.nativeEvent.locationX - tracker.startX;
            const dy = evt.nativeEvent.locationY - tracker.startY;
            if (Math.hypot(dx, dy) > TAP_MAX_SLOP_PX) {
              tracker.moved = true;
            }
          }
        },
        onPanResponderRelease: (evt: GestureResponderEvent) => {
          const tracker = gestureTrackerRef.current;
          if (tracker.pinchActive) {
            tracker.pinchActive = false;
            pinchZoomHandlerRef.current(zoomRatioRef.current, true);
            return;
          }
          if (!tracker.wasPinch && !tracker.moved) {
            const point = mapTapToNormalizedPoint(
              evt.nativeEvent.locationX,
              evt.nativeEvent.locationY,
              frameRef.current,
            );
            if (point) {
              tapFocusHandlerRef.current(point.x, point.y);
            }
          }
        },
        onPanResponderTerminate: () => {
          const tracker = gestureTrackerRef.current;
          if (tracker.pinchActive) {
            tracker.pinchActive = false;
            pinchZoomHandlerRef.current(zoomRatioRef.current, true);
          }
        },
      }),
    [],
  );

  const handleViewportLayout = (event: LayoutChangeEvent) => {
    const { width, height } = event.nativeEvent.layout;
    if (width !== containerSize.width || height !== containerSize.height) {
      setContainerSize({ width, height });
    }
  };

  const canRenderCamera =
    controller.nativeAvailable && controller.cameraPermission === 'granted';

  return (
    <View testID="camera-screen" style={styles.root}>
      {!canRenderCamera ? (
        <PermissionFallbackView
          nativeAvailable={controller.nativeAvailable}
          cameraPermission={controller.cameraPermission}
          onRequestPermission={controller.requestCameraPermission}
          onOpenSettings={controller.openAppSettings}
          onOpenDiagnostics={() => {
            setDiagnosticsVisible(true);
          }}
        />
      ) : (
        <View
          testID="camera-viewport"
          onLayout={handleViewportLayout}
          style={styles.viewport}>
          <CameraPreviewContainer
            testID="primary-camera-preview"
            style={StyleSheet.absoluteFill}
            isActive={controller.isPreviewActive}
            resizeMode="cover"
            implementationMode="performance"
            aspectRatio={controller.aspectRatio}
            overlayLabel={
              controller.isPreviewActive ? undefined : 'Starting Camera...'
            }
          />

          {/* Interactive Gesture Surface (pinch-to-zoom + tap-to-focus) */}
          <View
            testID="viewfinder-gesture-surface"
            style={StyleSheet.absoluteFill}
            {...viewfinderPanResponder.panHandlers}>
            <ViewfinderOverlays
              frame={viewfinderFrame}
              gridEnabled={controller.gridEnabled}
              levelEnabled={controller.levelEnabled}
              levelOffsetDegrees={controller.orientation.levelOffsetDegrees}
              isLevel={controller.orientation.isLevel}
              isFlat={controller.orientation.isFlat}
              focusReticle={controller.focusReticle}
              exposure={controller.exposure}
              onChangeExposureIndex={controller.handleChangeExposureIndex}
              onSetReticleInteracting={controller.setReticleInteracting}
              countdownRemaining={controller.countdownRemaining}
              shutterFlashVisible={controller.shutterFlashVisible}
            />
          </View>

          <TopUtilityBar
            topInset={safeAreaInsets.top}
            captureMode={controller.captureMode}
            flashMode={controller.flashMode}
            hasFlashUnit={controller.activeCapabilities.hasFlashUnit}
            timerSeconds={controller.timerSeconds}
            aspectRatio={controller.aspectRatio}
            gridEnabled={controller.gridEnabled}
            levelEnabled={controller.levelEnabled}
            isFixedFocus={controller.activeCapabilities.isFixedFocus}
            isRecording={controller.recordingStatus.isRecording}
            recordingStatus={controller.recordingStatus}
            displayRecordingDurationMs={controller.displayRecordingDurationMs}
            orientationDegrees={controller.orientation.orientationDegrees}
            stillConfig={controller.stillConfig}
            monitoringStatus={controller.monitoringStatus}
            videoConfig={controller.videoConfig}
            audioInputs={controller.audioInputs}
            audioPermissionGranted={controller.audioPermission === 'granted'}
            onCycleFlash={controller.cycleFlash}
            onCycleTimer={controller.cycleTimer}
            onCycleAspect={controller.cycleAspect}
            onToggleGrid={controller.toggleGrid}
            onToggleLevel={controller.toggleLevel}
            onOpenDiagnostics={() => {
              setDiagnosticsVisible(true);
            }}
            onOpenFormatSheet={() => {
              setFormatSheetVisible(true);
            }}
            onToggleHistogram={controller.toggleHistogram}
            onToggleFocusPeaking={controller.toggleFocusPeaking}
            onToggleZebra={controller.toggleZebra}
            onOpenPresets={() => {
              setPresetsVisible(true);
            }}
            onOpenVideoSettings={() => {
              setVideoSettingsVisible(true);
            }}
          />

          <LiveHistogramOverlay
            topOffset={safeAreaInsets.top + 104}
            monitoringStatus={controller.monitoringStatus}
            histogram={controller.histogram}
            onToggleRgb={controller.toggleRgbHistogram}
          />

          {/* Status & Capability Banners */}
          <View
            pointerEvents="box-none"
            style={[
              styles.bannerStack,
              controller.captureMode === 'PRO' && styles.bannerStackPro,
            ]}>
            {controller.sessionState === 'RECOVERING' && (
              <View testID="camera-recovering-banner" style={styles.infoBanner}>
                <Text style={styles.bannerText}>Reconnecting camera...</Text>
              </View>
            )}

            {controller.cameraError != null && (
              <View testID="camera-error-banner" style={styles.errorBanner}>
                <Text style={styles.bannerText}>{controller.cameraError}</Text>
                <PillControl
                  testID="retry-preview-button"
                  compact
                  tone="accent"
                  label="Retry"
                  onPress={controller.retryPreview}
                />
              </View>
            )}

            {controller.actionError != null && (
              <View testID="camera-action-error-banner" style={styles.errorBanner}>
                <Text style={styles.bannerText}>{controller.actionError}</Text>
                <PillControl
                  testID="dismiss-action-error-button"
                  compact
                  label="Dismiss"
                  onPress={controller.clearActionError}
                />
              </View>
            )}

            {controller.captureMode === 'VIDEO' &&
              controller.audioPermission !== 'granted' &&
              !controller.recordingStatus.isRecording && (
                <View testID="silent-video-banner" style={styles.warningBanner}>
                  <Text style={styles.warningBannerText}>
                    Microphone off — recording silent video
                  </Text>
                  <PillControl
                    testID="allow-mic-button"
                    compact
                    tone="accent"
                    label={
                      controller.audioPermission === 'blocked'
                        ? 'Settings'
                        : 'Allow Mic'
                    }
                    onPress={
                      controller.audioPermission === 'blocked'
                        ? controller.openAppSettings
                        : controller.requestAudioPermission
                    }
                  />
                </View>
              )}
          </View>

          {controller.captureMode === 'PRO' && (
            <ProControlsBar
              bottomInset={safeAreaInsets.bottom}
              capabilities={controller.activeCapabilities}
              proControlState={controller.proControlState}
              proTelemetry={controller.proTelemetry}
              exposure={controller.exposure}
              activeDial={controller.activeProDial}
              manualLensOptions={controller.manualLensOptions}
              activeManualLensId={controller.activeManualLensId}
              disabled={
                controller.isCapturing ||
                controller.burstStatus.isActive ||
                controller.countdownRemaining != null
              }
              onSelectDial={controller.setActiveProDial}
              onUpdateProControls={controller.updateProControls}
              onResetProControls={controller.resetProControlsToAuto}
              onToggleAfLock={controller.toggleAfLock}
              onToggleAeLock={controller.toggleAeLock}
              onChangeExposureIndex={controller.handleChangeExposureIndex}
              onSelectManualLens={controller.selectManualLensOption}
            />
          )}

          <BottomCaptureDock
            bottomInset={safeAreaInsets.bottom}
            captureMode={controller.captureMode}
            lensPresets={controller.lensPresets}
            activePresetId={controller.activePresetId}
            zoomRatio={controller.zoomRatio}
            isFixedFocus={controller.activeCapabilities.isFixedFocus}
            isPreviewActive={controller.isPreviewActive}
            isCapturing={controller.isCapturing}
            countdownRemaining={controller.countdownRemaining}
            timerSeconds={controller.timerSeconds}
            supportsBurstCapture={
              controller.activeCapabilities.supportsBurstCapture
            }
            stillFormat={controller.stillConfig.format}
            burstStatus={controller.burstStatus}
            recordingStatus={controller.recordingStatus}
            latestCapture={controller.latestCapture}
            orientationDegrees={controller.orientation.orientationDegrees}
            onSelectPreset={controller.selectLensPreset}
            onSelectMode={controller.selectCaptureMode}
            onPressCapture={controller.triggerPrimaryCapture}
            onStartBurst={controller.startBurst}
            onStopBurst={controller.stopBurst}
            onTogglePauseResume={controller.togglePauseResumeRecording}
            onFlipCamera={controller.flipCamera}
            onOpenLatestCapture={() => {
              if (controller.latestCapture) {
                setLatestCaptureVisible(true);
              }
            }}
          />
        </View>
      )}

      <DiagnosticsSettingsModal
        visible={diagnosticsVisible}
        onClose={() => {
          setDiagnosticsVisible(false);
        }}
        activeCapabilities={controller.activeCapabilities}
        capabilityMatrix={controller.capabilityMatrix}
        lensFacing={controller.lensFacing}
        aspectRatio={controller.aspectRatio}
        timerSeconds={controller.timerSeconds}
        flashMode={controller.flashMode}
        gridEnabled={controller.gridEnabled}
        levelEnabled={controller.levelEnabled}
        zoomRatio={controller.zoomRatio}
        isPreviewActive={controller.isPreviewActive}
        cameraPermission={controller.cameraPermission}
        audioPermission={controller.audioPermission}
      />

      <FormatResolutionModal
        visible={formatSheetVisible}
        onClose={() => {
          setFormatSheetVisible(false);
        }}
        capabilities={controller.activeCapabilities}
        stillConfig={controller.stillConfig}
        supportedResolutions={controller.supportedStillResolutions}
        monitoringStatus={controller.monitoringStatus}
        onUpdateStillConfig={controller.updateStillConfig}
        onUpdateMonitoringConfig={controller.updateMonitoringConfig}
      />

      <ProPresetsModal
        visible={presetsVisible}
        onClose={() => {
          setPresetsVisible(false);
        }}
        presets={controller.presets}
        onSaveCurrentPreset={controller.saveCurrentPreset}
        onApplyPreset={controller.applyPreset}
        onRenamePreset={controller.renamePreset}
        onDeletePreset={controller.deletePreset}
      />

      <VideoSettingsModal
        visible={videoSettingsVisible}
        onClose={() => {
          setVideoSettingsVisible(false);
        }}
        videoConfig={controller.videoConfig}
        audioInputs={controller.audioInputs}
        isRecording={controller.recordingStatus.isRecording}
        onUpdateVideoConfig={controller.updateVideoConfig}
        onResetVideoConfig={controller.resetVideoSettings}
        onSelectAudioInput={controller.selectAudioInput}
      />

      <LatestCaptureModal
        visible={latestCaptureVisible}
        capture={controller.latestCapture}
        onClose={() => {
          setLatestCaptureVisible(false);
        }}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  root: {
    flex: 1,
    backgroundColor: colors.void,
  },
  viewport: {
    flex: 1,
    backgroundColor: colors.void,
  },
  bannerStack: {
    position: 'absolute',
    left: spacing.md,
    right: spacing.md,
    bottom: 210,
    gap: spacing.xs,
    alignItems: 'center',
    zIndex: zIndex.hud,
  },
  bannerStackPro: {
    bottom: 276,
  },
  infoBanner: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.glassBorder,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.xs,
  },
  warningBanner: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.warning,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.xs,
  },
  errorBanner: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.danger,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.xs,
  },
  bannerText: {
    ...typography.caption,
    color: colors.textPrimary,
    flexShrink: 1,
  },
  warningBannerText: {
    ...typography.caption,
    color: colors.warning,
    flexShrink: 1,
  },
});
