import React from 'react';
import ReactTestRenderer from 'react-test-renderer';
import App from '../App';
import * as diagnostics from '../src/native/diagnostics';

jest.mock(
  'react-native-safe-area-context',
  () => require('react-native-safe-area-context/jest/mock').default,
);

describe('App foundation smoke test', () => {
  afterEach(() => {
    jest.restoreAllMocks();
  });

  it('renders Fabric preview container and TurboModule diagnostics output', async () => {
    jest
      .spyOn(diagnostics, 'isNativeDiagnosticsAvailable')
      .mockReturnValue(true);
    jest.spyOn(diagnostics, 'getRuntimeDiagnostics').mockResolvedValue({
      platform: 'android',
      manufacturer: 'samsung',
      model: 'SM-S931B',
      brand: 'samsung',
      device: 'pa1q',
      sdkInt: 35,
      osRelease: '15',
      supportedAbis: ['arm64-v8a'],
      appVersion: '1.0',
      buildType: 'debug',
      newArchEnabled: true,
      runtimeTimestampMs: 1700000000000,
      echo: 'shutterly-ping',
    });

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<App />);
    });

    const preview = renderer?.root.findByType('ShutterlyCameraPreview' as never);
    expect(preview).toBeDefined();
    expect(preview?.props.testID).toBe('fabric-preview-container');

    const diagnosticsOutput = renderer?.root.findByProps({
      testID: 'diagnostics-output',
    });
    expect(diagnosticsOutput).toBeDefined();
  });

  it('renders unavailable state gracefully when NativeDiagnostics is absent', async () => {
    jest
      .spyOn(diagnostics, 'isNativeDiagnosticsAvailable')
      .mockReturnValue(false);

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(<App />);
    });

    const textNodes = renderer?.root
      .findAllByType('Text' as never)
      .map(node => node.props.children);
    expect(textNodes).toContain(
      'NativeDiagnostics TurboModule unavailable in current runtime.',
    );
  });
});
