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
import {
  colors,
  PillControl,
  radii,
  spacing,
  typography,
  zIndex,
} from '../../shared';
import { GuidedPermissionView } from './components/GuidedPermissionView';
import { GuidedTopBar } from './components/GuidedTopBar';
import { LiveGuidanceHud } from './components/LiveGuidanceHud';
import { OverlayControlsPanel } from './components/OverlayControlsPanel';
import { ReferenceLibraryModal } from './components/ReferenceLibraryModal';
import { ReferenceOverlay } from './components/ReferenceOverlay';
import { SessionCompareModal } from './components/SessionCompareModal';
import {
  computeTouchAngleDegrees,
  computeTouchDistance,
} from './guidedGeometry';
import { formatMatchScorePercent } from './guidanceCopy';
import type { OverlayTransform } from './types';
import { useGuidedController } from './useGuidedController';
import { useGuidedOverlay } from './useGuidedOverlay';

type OverlayGestureState = {
  mode: 'idle' | 'drag' | 'pinch';
  base: OverlayTransform;
  startDistance: number;
  startAngleDegrees: number;
  lastX: number;
  lastY: number;
  totalDx: number;
  totalDy: number;
};

export function GuidedScreen(): React.JSX.Element {
  const safeAreaInsets = useSafeAreaInsets();
  const controller = useGuidedController();
  const overlay = useGuidedOverlay();

  const [libraryVisible, setLibraryVisible] = useState(false);
  const [compareVisible, setCompareVisible] = useState(false);
  const [overlayControlsVisible, setOverlayControlsVisible] = useState(false);
  const [viewportSize, setViewportSize] = useState({ width: 0, height: 0 });
  const [hudHeight, setHudHeight] = useState(0);

  const transformRef = useRef(overlay.transform);
  transformRef.current = overlay.transform;
  const pinchRef = useRef(overlay.pinch);
  pinchRef.current = overlay.pinch;
  const dragRef = useRef(overlay.drag);
  dragRef.current = overlay.drag;

  const gestureRef = useRef<OverlayGestureState>({
    mode: 'idle',
    base: overlay.transform,
    startDistance: 0,
    startAngleDegrees: 0,
    lastX: 0,
    lastY: 0,
    totalDx: 0,
    totalDy: 0,
  });

  const overlayPanResponder = useMemo(
    () =>
      PanResponder.create({
        onStartShouldSetPanResponder: () => true,
        onMoveShouldSetPanResponder: () => true,
        onPanResponderGrant: (evt: GestureResponderEvent) => {
          const touches = evt.nativeEvent.touches;
          if (touches && touches.length >= 2) {
            const distance = computeTouchDistance(
              touches[0].pageX,
              touches[0].pageY,
              touches[1].pageX,
              touches[1].pageY,
            );
            const angle = computeTouchAngleDegrees(
              touches[0].pageX,
              touches[0].pageY,
              touches[1].pageX,
              touches[1].pageY,
            );
            gestureRef.current = {
              mode: 'pinch',
              base: transformRef.current,
              startDistance: distance,
              startAngleDegrees: angle,
              lastX: 0,
              lastY: 0,
              totalDx: 0,
              totalDy: 0,
            };
            return;
          }
          const touch = touches?.[0];
          gestureRef.current = {
            mode: 'drag',
            base: transformRef.current,
            startDistance: 0,
            startAngleDegrees: 0,
            lastX: touch?.pageX ?? evt.nativeEvent.locationX,
            lastY: touch?.pageY ?? evt.nativeEvent.locationY,
            totalDx: 0,
            totalDy: 0,
          };
        },
        onPanResponderMove: (evt: GestureResponderEvent) => {
          const touches = evt.nativeEvent.touches;
          const gesture = gestureRef.current;

          if (touches && touches.length >= 2) {
            const distance = computeTouchDistance(
              touches[0].pageX,
              touches[0].pageY,
              touches[1].pageX,
              touches[1].pageY,
            );
            const angle = computeTouchAngleDegrees(
              touches[0].pageX,
              touches[0].pageY,
              touches[1].pageX,
              touches[1].pageY,
            );
            if (gesture.mode !== 'pinch' || gesture.startDistance <= 1) {
              gestureRef.current = {
                ...gesture,
                mode: 'pinch',
                base: transformRef.current,
                startDistance: distance,
                startAngleDegrees: angle,
                totalDx: 0,
                totalDy: 0,
              };
              return;
            }
            pinchRef.current(
              gesture.base,
              gesture.startDistance,
              distance,
              gesture.startAngleDegrees,
              angle,
            );
            return;
          }

          const touch = touches?.[0];
          const x = touch?.pageX ?? evt.nativeEvent.locationX;
          const y = touch?.pageY ?? evt.nativeEvent.locationY;
          if (gesture.mode !== 'drag') {
            gestureRef.current = {
              ...gesture,
              mode: 'drag',
              base: transformRef.current,
              lastX: x,
              lastY: y,
              totalDx: 0,
              totalDy: 0,
            };
            return;
          }
          const dx = x - gesture.lastX;
          const dy = y - gesture.lastY;
          gesture.lastX = x;
          gesture.lastY = y;
          gesture.totalDx += dx;
          gesture.totalDy += dy;
          dragRef.current(gesture.base, gesture.totalDx, gesture.totalDy);
        },
        onPanResponderRelease: () => {
          gestureRef.current.mode = 'idle';
        },
        onPanResponderTerminate: () => {
          gestureRef.current.mode = 'idle';
        },
      }),
    [],
  );

  const handleViewportLayout = (event: LayoutChangeEvent) => {
    const { width, height } = event.nativeEvent.layout;
    if (width !== viewportSize.width || height !== viewportSize.height) {
      setViewportSize({ width, height });
    }
  };

  const canRenderStudio =
    controller.nativeCameraAvailable &&
    controller.nativeGuidedAvailable &&
    controller.cameraPermission === 'granted';
  const sessionActive = controller.session?.status === 'ACTIVE';
  const activeReference = controller.activeReference;
  const cutoutAvailable = Boolean(activeReference?.signature?.personMaskUri);
  const combinedReferenceError =
    controller.referenceError ?? controller.actionError;
  const captureToast =
    controller.lastCaptureEvent?.success &&
    controller.lastCaptureEvent.matchScore != null
      ? `Captured — ${formatMatchScorePercent(
          controller.lastCaptureEvent.matchScore,
        )} match`
      : controller.lastCaptureEvent?.success
        ? 'Captured guided photo'
        : null;
  const overlayPanelTop = safeAreaInsets.top + 108;
  const effectiveHudHeight = hudHeight > 0 ? hudHeight : 240;
  const availableOverlayHeight =
    viewportSize.height > 0
      ? Math.max(
          160,
          viewportSize.height - overlayPanelTop - effectiveHudHeight - spacing.lg,
        )
      : 360;
  const bannerBottom =
    hudHeight > 0 ? hudHeight + spacing.xs : 232;

  return (
    <View testID="guided-screen" style={styles.root}>
      {!canRenderStudio ? (
        <GuidedPermissionView
          nativeCameraAvailable={controller.nativeCameraAvailable}
          nativeGuidedAvailable={controller.nativeGuidedAvailable}
          cameraPermission={controller.cameraPermission}
          onRequestPermission={() => {
            controller.requestCameraPermission();
          }}
          onOpenSettings={() => {
            controller.openAppSettings();
          }}
        />
      ) : (
        <View
          testID="guided-viewport"
          onLayout={handleViewportLayout}
          style={styles.viewport}>
          <CameraPreviewContainer
            testID="guided-camera-preview"
            style={StyleSheet.absoluteFill}
            isActive={controller.isPreviewActive}
            resizeMode="cover"
            implementationMode="performance"
            aspectRatio="full"
            overlayLabel={
              controller.isPreviewActive
                ? undefined
                : 'Starting Guided Camera...'
            }
          />

          <View
            testID="guided-overlay-gesture-surface"
            style={StyleSheet.absoluteFill}
            {...overlayPanResponder.panHandlers}>
            <ReferenceOverlay
              reference={activeReference}
              mode={overlay.mode}
              transform={overlay.transform}
            />
          </View>

          <GuidedTopBar
            topInset={safeAreaInsets.top}
            reference={activeReference}
            sessionActive={sessionActive}
            attemptsCount={controller.attempts.length}
            lensFacing={controller.lensFacing}
            overlayControlsVisible={overlayControlsVisible}
            onOpenLibrary={() => {
              setLibraryVisible(true);
            }}
            onOpenCompare={() => {
              setCompareVisible(true);
            }}
            onFlipCamera={() => {
              controller.flipCamera();
            }}
            onToggleOverlayControls={() => {
              setOverlayControlsVisible(prev => !prev);
            }}
          />

          {overlayControlsVisible && (
            <View
              pointerEvents="box-none"
              style={[styles.overlayControlsWrap, { top: overlayPanelTop }]}>
              <OverlayControlsPanel
                transform={overlay.transform}
                mode={overlay.mode}
                cutoutAvailable={cutoutAvailable}
                onModeChange={overlay.setMode}
                onTransformChange={overlay.updateTransform}
                onRotateQuarterTurn={overlay.rotateQuarterTurn}
                onReset={overlay.resetTransform}
                style={{ maxHeight: availableOverlayHeight }}
              />
            </View>
          )}

          <View
            pointerEvents="box-none"
            style={[styles.bannerStack, { bottom: bannerBottom }]}>
            {controller.previewError != null && (
              <View testID="guided-preview-error-banner" style={styles.errorBanner}>
                <Text style={styles.bannerText}>{controller.previewError}</Text>
              </View>
            )}
            {controller.actionError != null && (
              <View testID="guided-action-error-banner" style={styles.errorBanner}>
                <Text style={styles.bannerText}>{controller.actionError}</Text>
                <PillControl
                  testID="guided-dismiss-error-button"
                  compact
                  label="Dismiss"
                  onPress={controller.clearActionError}
                />
              </View>
            )}
            {captureToast != null && (
              <View testID="guided-capture-toast" style={styles.successBanner}>
                <Text style={styles.successBannerText}>{captureToast}</Text>
                <PillControl
                  testID="guided-open-compare-toast-button"
                  compact
                  tone="accent"
                  label="Compare"
                  onPress={() => {
                    setCompareVisible(true);
                  }}
                />
              </View>
            )}
          </View>

          <LiveGuidanceHud
            guidance={controller.guidance}
            sessionActive={sessionActive}
            autoCaptureEnabled={controller.captureConfig.autoCaptureEnabled}
            isPreviewActive={controller.isPreviewActive}
            activeReferenceReady={
              activeReference?.analysisState === 'READY'
            }
            isStartingSession={controller.isStartingSession}
            isStoppingSession={controller.isStoppingSession}
            isCapturing={controller.isCapturing}
            bottomInset={safeAreaInsets.bottom}
            onHeightChange={setHudHeight}
            onStartSession={() => {
              controller.startSession();
            }}
            onStopSession={() => {
              controller.stopSession();
            }}
            onToggleAutoCapture={() => {
              controller.setAutoCaptureEnabled(
                !controller.captureConfig.autoCaptureEnabled,
              );
            }}
            onManualCapture={() => {
              controller.triggerManualCapture();
            }}
          />
        </View>
      )}

      <ReferenceLibraryModal
        visible={libraryVisible}
        references={controller.references}
        activeReferenceId={controller.activeReferenceId}
        sessionActive={sessionActive}
        isLoading={controller.isLoadingReferences}
        isImporting={controller.isImportingReference}
        preparingReferenceId={controller.preparingReferenceId}
        errorMessage={combinedReferenceError}
        onClose={() => {
          setLibraryVisible(false);
        }}
        onImport={() => {
          controller.importReferenceFromPicker();
        }}
        onSelect={referenceId => {
          controller.selectReference(referenceId);
        }}
        onPrepare={referenceId => {
          controller.prepareReference(referenceId);
        }}
        onRename={(referenceId, title) => {
          controller.renameReference(referenceId, title);
        }}
        onDelete={referenceId => {
          controller.deleteReference(referenceId);
        }}
      />

      <SessionCompareModal
        visible={compareVisible}
        reference={activeReference}
        references={controller.references}
        session={controller.session}
        attempts={controller.attempts}
        onClose={() => {
          setCompareVisible(false);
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
  overlayControlsWrap: {
    position: 'absolute',
    left: spacing.md,
    zIndex: zIndex.hud,
  },
  bannerStack: {
    position: 'absolute',
    left: spacing.md,
    right: spacing.md,
    gap: spacing.xs,
    alignItems: 'center',
    zIndex: zIndex.hud,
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
  successBanner: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    backgroundColor: colors.scrimStrong,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.success,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.xs,
  },
  bannerText: {
    ...typography.caption,
    color: colors.textPrimary,
    flexShrink: 1,
  },
  successBannerText: {
    ...typography.caption,
    color: colors.success,
    fontWeight: '700',
    flexShrink: 1,
  },
});
