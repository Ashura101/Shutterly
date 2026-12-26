import React from 'react';
import { Text } from 'react-native';
import ReactTestRenderer from 'react-test-renderer';
import type { GuidedReference } from '../../../native';
import { OverlayControlsPanel } from '../components/OverlayControlsPanel';
import { ReferenceOverlay } from '../components/ReferenceOverlay';
import { DEFAULT_OVERLAY_TRANSFORM } from '../guidedGeometry';
import { useGuidedOverlay } from '../useGuidedOverlay';

function sampleReference(): GuidedReference {
  return {
    id: 'ref_1',
    title: 'Studio Light',
    imageUri: 'file:///managed/ref_1/source.jpg',
    thumbnailUri: 'file:///managed/ref_1/thumb.jpg',
    widthPx: 1200,
    heightPx: 1600,
    aspectRatio: 0.75,
    tags: [],
    analysisState: 'READY',
    signature: {
      schemaVersion: 1,
      confidence: 0.9,
      landmarkCount: 33,
      personMaskUri: 'file:///managed/ref_1/person_mask.png',
    },
    createdAtMs: 1,
    updatedAtMs: 2,
  };
}

describe('ReferenceOverlay', () => {
  it('renders full-image and person-cutout sources with transform styling', async () => {
    const reference = sampleReference();
    const transform = {
      opacity: 0.7,
      scale: 1.5,
      rotationDegrees: 15,
      offsetX: 20,
      offsetY: -10,
    };
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <ReferenceOverlay
          reference={reference}
          mode="FULL"
          transform={transform}
        />,
      );
    });
    let image = renderer?.root.findByProps({
      testID: 'guided-reference-overlay-image',
    });
    expect(image?.props.source).toEqual({
      uri: 'file:///managed/ref_1/source.jpg',
    });
    expect(image?.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          opacity: 0.7,
          transform: [
            { translateX: 20 },
            { translateY: -10 },
            { rotate: '15deg' },
            { scale: 1.5 },
          ],
        }),
      ]),
    );

    await ReactTestRenderer.act(async () => {
      renderer?.update(
        <ReferenceOverlay
          reference={reference}
          mode="CUTOUT"
          transform={transform}
        />,
      );
    });
    image = renderer?.root.findByProps({
      testID: 'guided-reference-overlay-image',
    });
    expect(image?.props.source).toEqual({
      uri: 'file:///managed/ref_1/person_mask.png',
    });
    expect(image?.props.accessibilityLabel).toBe(
      'Person-only reference overlay',
    );
    expect(image?.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          opacity: 0.7,
          transform: [
            { translateX: 20 },
            { translateY: -10 },
            { rotate: '15deg' },
            { scale: 1.5 },
          ],
        }),
      ]),
    );

    await ReactTestRenderer.act(async () => {
      renderer?.update(
        <ReferenceOverlay reference={null} mode="FULL" transform={transform} />,
      );
    });
    expect(
      renderer?.root.findAllByProps({ testID: 'guided-reference-overlay' }),
    ).toHaveLength(0);
  });
});

describe('OverlayControlsPanel', () => {
  it('emits mode, opacity, rotation, offset, and reset changes', async () => {
    const onModeChange = jest.fn();
    const onTransformChange = jest.fn();
    const onRotateQuarterTurn = jest.fn();
    const onReset = jest.fn();
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;

    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <OverlayControlsPanel
          transform={DEFAULT_OVERLAY_TRANSFORM}
          mode="FULL"
          cutoutAvailable
          onModeChange={onModeChange}
          onTransformChange={onTransformChange}
          onRotateQuarterTurn={onRotateQuarterTurn}
          onReset={onReset}
        />,
      );
    });

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-overlay-mode-cutout-button' })
        .props.onPress();
      renderer?.root
        .findByProps({ testID: 'guided-overlay-rotate-right-button' })
        .props.onPress();
      renderer?.root
        .findByProps({ testID: 'guided-overlay-reset-button' })
        .props.onPress();
    });
    expect(onModeChange).toHaveBeenCalledWith('CUTOUT');
    expect(onRotateQuarterTurn).toHaveBeenCalledWith(1);
    expect(onReset).toHaveBeenCalledTimes(1);

    const opacityTrack = renderer?.root.findByProps({
      testID: 'guided-overlay-opacity-slider-track',
    });
    await ReactTestRenderer.act(async () => {
      opacityTrack?.props.onLayout({
        nativeEvent: { layout: { width: 200, height: 34 } },
      });
    });
    const touchEvt = {
      nativeEvent: { locationX: 100, locationY: 12, touches: [] },
      touchHistory: {
        touchBank: [],
        numberActiveTouches: 0,
        indexOfSingleActiveTouch: 0,
        mostRecentTimeStamp: Date.now(),
      },
    };
    await ReactTestRenderer.act(async () => {
      opacityTrack?.props.onResponderGrant(touchEvt);
      opacityTrack?.props.onResponderRelease(touchEvt);
    });
    expect(onTransformChange).toHaveBeenCalledWith(
      expect.objectContaining({ opacity: expect.any(Number) }),
    );

    const scaleTrack = renderer?.root.findByProps({
      testID: 'guided-overlay-scale-slider-track',
    });
    await ReactTestRenderer.act(async () => {
      scaleTrack?.props.onLayout({
        nativeEvent: { layout: { width: 200, height: 34 } },
      });
    });
    await ReactTestRenderer.act(async () => {
      scaleTrack?.props.onResponderGrant(touchEvt);
      scaleTrack?.props.onResponderRelease(touchEvt);
    });
    expect(onTransformChange).toHaveBeenCalledWith(
      expect.objectContaining({ scale: expect.any(Number) }),
    );

    const rotationTrack = renderer?.root.findByProps({
      testID: 'guided-overlay-rotation-slider-track',
    });
    await ReactTestRenderer.act(async () => {
      rotationTrack?.props.onLayout({
        nativeEvent: { layout: { width: 200, height: 34 } },
      });
    });
    const rotationEvt = {
      ...touchEvt,
      nativeEvent: { ...touchEvt.nativeEvent, locationX: 150 },
    };
    await ReactTestRenderer.act(async () => {
      rotationTrack?.props.onResponderGrant(rotationEvt);
    });
    expect(onTransformChange).toHaveBeenCalledWith(
      expect.objectContaining({ rotationDegrees: expect.any(Number) }),
    );

    const xTrack = renderer?.root.findByProps({
      testID: 'guided-overlay-offset-x-slider-track',
    });
    const yTrack = renderer?.root.findByProps({
      testID: 'guided-overlay-offset-y-slider-track',
    });
    await ReactTestRenderer.act(async () => {
      xTrack?.props.onLayout({
        nativeEvent: { layout: { width: 200, height: 34 } },
      });
      yTrack?.props.onLayout({
        nativeEvent: { layout: { width: 200, height: 34 } },
      });
    });
    await ReactTestRenderer.act(async () => {
      xTrack?.props.onResponderGrant(touchEvt);
      yTrack?.props.onResponderGrant(touchEvt);
    });
    expect(onTransformChange).toHaveBeenCalledWith(
      expect.objectContaining({ offsetX: expect.any(Number) }),
    );
    expect(onTransformChange).toHaveBeenCalledWith(
      expect.objectContaining({ offsetY: expect.any(Number) }),
    );

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('disables cutout mode and shows a hint when the mask is unavailable', async () => {
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <OverlayControlsPanel
          transform={DEFAULT_OVERLAY_TRANSFORM}
          mode="FULL"
          cutoutAvailable={false}
          onModeChange={jest.fn()}
          onTransformChange={jest.fn()}
          onRotateQuarterTurn={jest.fn()}
          onReset={jest.fn()}
        />,
      );
    });
    const cutoutButton = renderer?.root.findByProps({
      testID: 'guided-overlay-mode-cutout-button',
    });
    expect(cutoutButton?.props.disabled).toBe(true);
    expect(
      renderer?.root.findByProps({ testID: 'guided-cutout-unavailable-hint' }),
    ).toBeDefined();
  });
});

function OverlayHookHarness({ onReady }: { onReady: (api: ReturnType<typeof useGuidedOverlay>) => void }) {
  const overlay = useGuidedOverlay();
  onReady(overlay);
  return <Text testID="overlay-hook-state">{`${overlay.mode}:${overlay.transform.opacity}:${overlay.transform.scale}:${overlay.transform.rotationDegrees}:${overlay.transform.offsetX}:${overlay.transform.offsetY}`}</Text>;
}

describe('useGuidedOverlay hook', () => {
  it('tracks mode toggles, transform controls, gestures, and reset', async () => {
    let api: ReturnType<typeof useGuidedOverlay> | undefined;
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <OverlayHookHarness
          onReady={value => {
            api = value;
          }}
        />,
      );
    });
    await ReactTestRenderer.act(async () => {
      api?.updateTransform({ opacity: 0.8 });
      api?.toggleMode();
      api?.rotateQuarterTurn(1);
    });
    expect(api?.mode).toBe('CUTOUT');
    expect(api?.transform).toMatchObject({
      opacity: 0.8,
      rotationDegrees: 90,
    });

    await ReactTestRenderer.act(async () => {
      api?.drag(api.transform, 30, -10);
    });
    expect(api?.transform).toMatchObject({
      offsetX: 30,
      offsetY: -10,
    });

    await ReactTestRenderer.act(async () => {
      api?.pinch(api.transform, 100, 200, 0, 30);
    });
    expect(api?.transform.scale).toBe(2);
    expect(api?.transform.rotationDegrees).toBe(120);

    await ReactTestRenderer.act(async () => {
      api?.resetTransform();
    });
    expect(api?.transform).toEqual(DEFAULT_OVERLAY_TRANSFORM);
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});
