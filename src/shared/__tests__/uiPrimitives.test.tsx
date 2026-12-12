import React from 'react';
import { Text } from 'react-native';
import ReactTestRenderer from 'react-test-renderer';
import {
  BottomSheetModal,
  computeShortestRotationDegrees,
  formatBitrateBps,
  formatDurationMs,
  formatExposureEv,
  formatFileSize,
  formatFocusDiopters,
  formatKelvin,
  formatShutterSpeedNs,
  formatShutterSpeedSec,
  IconButton,
  PillControl,
  PrecisionSlider,
  RotationAwareIcon,
  toFileUri,
} from '../index';

describe('shared UI primitives & helpers', () => {
  it('computes shortest rotation angles across 0/270 boundary', () => {
    expect(computeShortestRotationDegrees(0, 90)).toBe(90);
    expect(computeShortestRotationDegrees(0, 270)).toBe(-90);
    expect(computeShortestRotationDegrees(270, 0)).toBe(360);
    expect(computeShortestRotationDegrees(-90, 0)).toBe(0);
    expect(computeShortestRotationDegrees(90, 270)).toBe(270);
  });

  it('formats durations, file sizes, EV values, shutter, focus, kelvin, bitrate, and file URIs', () => {
    expect(formatDurationMs(0)).toBe('00:00');
    expect(formatDurationMs(65_400)).toBe('01:05');
    expect(formatDurationMs(-500)).toBe('00:00');

    expect(formatFileSize(512)).toBe('512 B');
    expect(formatFileSize(2048)).toBe('2.0 KB');
    expect(formatFileSize(2 * 1024 * 1024)).toBe('2.00 MB');

    expect(formatExposureEv(0)).toBe('0.0 EV');
    expect(formatExposureEv(1.3)).toBe('+1.3 EV');
    expect(formatExposureEv(-0.7)).toBe('-0.7 EV');

    expect(formatShutterSpeedNs(undefined)).toBe('AUTO');
    expect(formatShutterSpeedNs(50_000)).toBe('1/20000s');
    expect(formatShutterSpeedNs(16_666_667)).toBe('1/60s');
    expect(formatShutterSpeedNs(500_000_000)).toBe('0.5s');
    expect(formatShutterSpeedSec(0)).toBe('n/a');
    expect(formatShutterSpeedSec(1 / 250)).toBe('1/250s');

    expect(formatFocusDiopters(undefined)).toBe('AUTO');
    expect(formatFocusDiopters(0)).toBe('∞');
    expect(formatFocusDiopters(2.5)).toBe('2.5 D');

    expect(formatKelvin(undefined)).toBe('AUTO');
    expect(formatKelvin(5600)).toBe('5600K');

    expect(formatBitrateBps(45_000_000)).toBe('45 Mbps');
    expect(formatBitrateBps(8_500_000)).toBe('8.5 Mbps');

    expect(toFileUri('/cache/a.jpg')).toBe('file:///cache/a.jpg');
    expect(toFileUri('content://media/1')).toBe('content://media/1');
  });

  it('renders PillControl, IconButton, RotationAwareIcon, PrecisionSlider, and BottomSheetModal', async () => {
    const onPillPress = jest.fn();
    const onIconPress = jest.fn();
    const onSliderChange = jest.fn();
    const onCloseModal = jest.fn();
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;

    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <>
          <PillControl
            testID="test-pill"
            label="1×"
            selected
            onPress={onPillPress}
          />
          <IconButton
            testID="test-icon-btn"
            accessibilityLabel="Grid toggle"
            badgeText="3s"
            orientationDegrees={90}
            icon={<Text>G</Text>}
            onPress={onIconPress}
          />
          <RotationAwareIcon
            testID="test-rotation-wrapper"
            animated={false}
            orientationDegrees={270}>
            <Text>R</Text>
          </RotationAwareIcon>
          <PrecisionSlider
            testID="test-slider"
            label="Kelvin"
            min={2000}
            max={10000}
            step={100}
            value={5500}
            valueLabel="5500K"
            onChange={onSliderChange}
          />
          <BottomSheetModal
            visible
            testID="test-sheet"
            closeTestID="test-sheet-close"
            title="Sheet Title"
            onClose={onCloseModal}>
            <Text>Sheet Body</Text>
          </BottomSheetModal>
        </>,
      );
    });

    const pill = renderer?.root.findByProps({ testID: 'test-pill' });
    const iconBtn = renderer?.root.findByProps({ testID: 'test-icon-btn' });
    pill?.props.onPress();
    iconBtn?.props.onPress();

    expect(onPillPress).toHaveBeenCalledTimes(1);
    expect(onIconPress).toHaveBeenCalledTimes(1);
    expect(
      renderer?.root.findByProps({ testID: 'test-rotation-wrapper' }),
    ).toBeDefined();

    const sliderTrack = renderer?.root.findByProps({
      testID: 'test-slider-track',
    });
    await ReactTestRenderer.act(async () => {
      sliderTrack?.props.onLayout({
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
      sliderTrack?.props.onResponderGrant(touchEvt);
      sliderTrack?.props.onResponderRelease(touchEvt);
    });
    expect(onSliderChange).toHaveBeenCalledWith(6000, false);
    expect(onSliderChange).toHaveBeenCalledWith(6000, true);

    renderer?.root.findByProps({ testID: 'test-sheet-close' }).props.onPress();
    expect(onCloseModal).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});
