import React from 'react';
import { Text } from 'react-native';
import ReactTestRenderer from 'react-test-renderer';
import {
  computeShortestRotationDegrees,
  formatDurationMs,
  formatExposureEv,
  formatFileSize,
  IconButton,
  PillControl,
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

  it('formats durations, file sizes, EV values, and file URIs', () => {
    expect(formatDurationMs(0)).toBe('00:00');
    expect(formatDurationMs(65_400)).toBe('01:05');
    expect(formatDurationMs(-500)).toBe('00:00');

    expect(formatFileSize(512)).toBe('512 B');
    expect(formatFileSize(2048)).toBe('2.0 KB');
    expect(formatFileSize(2 * 1024 * 1024)).toBe('2.00 MB');

    expect(formatExposureEv(0)).toBe('0.0 EV');
    expect(formatExposureEv(1.3)).toBe('+1.3 EV');
    expect(formatExposureEv(-0.7)).toBe('-0.7 EV');

    expect(toFileUri('/cache/a.jpg')).toBe('file:///cache/a.jpg');
    expect(toFileUri('content://media/1')).toBe('content://media/1');
  });

  it('renders PillControl, IconButton, and RotationAwareIcon cleanly', async () => {
    const onPillPress = jest.fn();
    const onIconPress = jest.fn();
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
  });
});
