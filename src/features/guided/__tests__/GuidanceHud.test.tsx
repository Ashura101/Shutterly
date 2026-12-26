import React from 'react';
import ReactTestRenderer from 'react-test-renderer';
import type { GuidanceUpdatedEvent } from '../../../native';
import { LiveGuidanceHud } from '../components/LiveGuidanceHud';
import { GuidedPermissionView } from '../components/GuidedPermissionView';

function guidance(
  overrides: Partial<GuidanceUpdatedEvent> = {},
): GuidanceUpdatedEvent {
  return {
    sessionId: 'session_1',
    referenceId: 'ref_1',
    timestampMs: 100,
    overallScore: 0.91,
    confidence: 0.84,
    distanceCue: 'GOOD',
    horizontalCue: 'MOVE_LEFT',
    verticalCue: 'MOVED_DOWN' as never,
    poseCorrectionHint: 'Raise your left arm',
    autoCaptureState: 'ALIGNING',
    ...overrides,
  };
}

function renderHud(
  props: Partial<React.ComponentProps<typeof LiveGuidanceHud>> = {},
) {
  const callbacks = {
    onStartSession: jest.fn(),
    onStopSession: jest.fn(),
    onToggleAutoCapture: jest.fn(),
    onManualCapture: jest.fn(),
  };
  const merged = {
    guidance: null as GuidanceUpdatedEvent | null,
    sessionActive: true,
    autoCaptureEnabled: false,
    isPreviewActive: true,
    activeReferenceReady: true,
    isStartingSession: false,
    isStoppingSession: false,
    isCapturing: false,
    ...callbacks,
    ...props,
  };
  return { props: merged, callbacks };
}

describe('LiveGuidanceHud', () => {
  it('renders idle cues and starts a session when a ready reference is available', async () => {
    const { props, callbacks } = renderHud({
      guidance: null,
      sessionActive: false,
      autoCaptureEnabled: false,
    });
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<LiveGuidanceHud {...props} />);
    });

    expect(
      renderer?.root.findByProps({ testID: 'guided-score-value' }).props
        .children,
    ).toBe('0%');
    expect(
      renderer?.root.findByProps({ testID: 'guided-pose-hint' }).props
        .children,
    ).toBe('Waiting for live pose…');
    expect(
      renderer?.root.findByProps({ testID: 'guided-auto-capture-state' }).props
        .children,
    ).toBe('Auto-capture off');
    expect(
      renderer?.root.findAllByProps({ testID: 'guided-countdown-indicator' }),
    ).toHaveLength(0);

    const onHeightChange = jest.fn();
    await ReactTestRenderer.act(async () => {
      renderer?.update(
        <LiveGuidanceHud {...props} onHeightChange={onHeightChange} />,
      );
    });
    await ReactTestRenderer.act(async () => {
      renderer?.root.findByProps({ testID: 'guided-guidance-hud' }).props.onLayout({
        nativeEvent: { layout: { height: 268 } },
      });
    });
    expect(onHeightChange).toHaveBeenCalledWith(268);

    const startButton = renderer?.root.findByProps({
      testID: 'guided-start-session-button',
    });
    expect(startButton?.props.disabled).toBe(false);
    const manualButton = renderer?.root.findByProps({
      testID: 'guided-manual-shutter-button',
    });
    expect(manualButton?.props.disabled).toBe(true);
    const autoToggle = renderer?.root.findByProps({
      testID: 'guided-auto-capture-toggle',
    });
    expect(autoToggle?.props.disabled).toBe(true);

    await ReactTestRenderer.act(async () => {
      startButton?.props.onPress();
    });
    expect(callbacks.onStartSession).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('renders aligning cues, countdown state, and manual/auto controls in a live session', async () => {
    const { props, callbacks } = renderHud({
      guidance: guidance({
        distanceCue: 'MOVE_CLOSER',
        horizontalCue: 'MOVE_RIGHT',
        verticalCue: 'MOVE_UP',
      }),
      autoCaptureEnabled: true,
    });
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<LiveGuidanceHud {...props} />);
    });

    expect(
      renderer?.root.findByProps({ testID: 'guided-score-value' }).props
        .children,
    ).toBe('91%');
    expect(
      renderer?.root.findByProps({ testID: 'guided-confidence-value' }).props
        .children,
    ).toBe('Pose 84%');
    const textValues = renderer?.root
      .findAllByType('Text' as never)
      .map(node => node.props.children);
    expect(textValues).toContain('Move closer');
    expect(textValues).toContain('Move right');
    expect(textValues).toContain('Move up');
    expect(textValues).toContain('Raise your left arm');
    expect(textValues).toContain('Aligning pose…');

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-auto-capture-toggle' })
        .props.onPress();
      renderer?.root
        .findByProps({ testID: 'guided-manual-shutter-button' })
        .props.onPress();
      renderer?.root
        .findByProps({ testID: 'guided-stop-session-button' })
        .props.onPress();
    });
    expect(callbacks.onToggleAutoCapture).toHaveBeenCalledTimes(1);
    expect(callbacks.onManualCapture).toHaveBeenCalledTimes(1);
    expect(callbacks.onStopSession).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('shows the countdown indicator while auto-capture is counting down', async () => {
    const { props } = renderHud({
      guidance: guidance({
        autoCaptureState: 'COUNTDOWN',
        countdownSeconds: 2,
        overallScore: 0.96,
      }),
      autoCaptureEnabled: true,
    });
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<LiveGuidanceHud {...props} />);
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-countdown-indicator' }),
    ).toBeDefined();
    const textValues = renderer?.root
      .findAllByType('Text' as never)
      .map(node => node.props.children);
    expect(textValues).toContain('Hold still — capturing in 2s');
    expect(textValues).toContain('Hold still — capturing');
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('disables session start when preview/reference are not ready', async () => {
    const { props } = renderHud({
      sessionActive: false,
      isPreviewActive: false,
      activeReferenceReady: false,
    });
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<LiveGuidanceHud {...props} />);
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-start-session-button' })
        .props.disabled,
    ).toBe(true);
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('prompts for full torso framing when guidance has no matched pose', async () => {
    const { props } = renderHud({
      guidance: guidance({
        overallScore: 0,
        confidence: 0.47,
        distanceCue: 'UNKNOWN',
        horizontalCue: 'UNKNOWN',
        verticalCue: 'UNKNOWN',
        poseCorrectionHint: undefined,
        autoCaptureState: 'SEARCHING',
      }),
      autoCaptureEnabled: true,
    });
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<LiveGuidanceHud {...props} />);
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-pose-hint' }).props
        .children,
    ).toBe('Align full torso in frame…');
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});

describe('GuidedPermissionView', () => {
  it('surfaces unavailable native engines and permission recovery actions', async () => {
    const onRequest = jest.fn();
    const onOpenSettings = jest.fn();
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <GuidedPermissionView
          nativeCameraAvailable={false}
          nativeGuidedAvailable
          cameraPermission="granted"
          onRequestPermission={onRequest}
          onOpenSettings={onOpenSettings}
        />,
      );
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-permission-title' }).props
        .children,
    ).toBe('Camera Engine Unavailable');
    expect(
      renderer?.root.findAllByProps({ testID: 'guided-grant-camera-button' }),
    ).toHaveLength(0);

    await ReactTestRenderer.act(async () => {
      renderer?.update(
        <GuidedPermissionView
          nativeCameraAvailable
          nativeGuidedAvailable={false}
          cameraPermission="granted"
          onRequestPermission={onRequest}
          onOpenSettings={onOpenSettings}
        />,
      );
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-permission-title' }).props
        .children,
    ).toBe('Guided Engine Unavailable');

    await ReactTestRenderer.act(async () => {
      renderer?.update(
        <GuidedPermissionView
          nativeCameraAvailable
          nativeGuidedAvailable
          cameraPermission="blocked"
          onRequestPermission={onRequest}
          onOpenSettings={onOpenSettings}
        />,
      );
    });
    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-open-settings-button' })
        .props.onPress();
    });
    expect(onOpenSettings).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      renderer?.update(
        <GuidedPermissionView
          nativeCameraAvailable
          nativeGuidedAvailable
          cameraPermission="denied"
          onRequestPermission={onRequest}
          onOpenSettings={onOpenSettings}
        />,
      );
    });
    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-grant-camera-button' })
        .props.onPress();
    });
    expect(onRequest).toHaveBeenCalledTimes(1);
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});
