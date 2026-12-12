import {
  getRuntimeDiagnostics,
  isNativeDiagnosticsAvailable,
  NativeBridgeUnavailableError,
  normalizeRuntimeDiagnostics,
} from '../diagnostics';
import type { Spec as NativeDiagnosticsSpec } from '../specs/NativeDiagnostics';

describe('NativeDiagnostics TS wrapper', () => {
  it('normalizes runtime diagnostics payload fields and filters empty ABIs', () => {
    const normalized = normalizeRuntimeDiagnostics({
      platform: ' android ',
      manufacturer: 'samsung',
      model: ' SM-S931B ',
      brand: ' ',
      device: 'pa1q',
      sdkInt: 35.8,
      osRelease: '15',
      supportedAbis: [' arm64-v8a ', '', '  ', 'armeabi-v7a'],
      appVersion: '1.0',
      buildType: 'debug',
      newArchEnabled: true,
      runtimeTimestampMs: 1700000000000,
      echo: '  hello  ',
    });

    expect(normalized).toEqual({
      platform: 'android',
      manufacturer: 'samsung',
      model: 'SM-S931B',
      brand: 'unknown',
      device: 'pa1q',
      sdkInt: 35,
      osRelease: '15',
      supportedAbis: ['arm64-v8a', 'armeabi-v7a'],
      appVersion: '1.0',
      buildType: 'debug',
      newArchEnabled: true,
      runtimeTimestampMs: 1700000000000,
      echo: 'hello',
    });
  });

  it('invokes NativeDiagnostics module with trimmed echo and returns normalized payload', async () => {
    const getRuntimeDiagnosticsMock = jest.fn().mockResolvedValue({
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
      runtimeTimestampMs: 42,
      echo: 'ping-test',
    });

    const fakeSpec: NativeDiagnosticsSpec = {
      getRuntimeDiagnostics: getRuntimeDiagnosticsMock,
      getConstants: () => ({}),
    };

    expect(isNativeDiagnosticsAvailable(fakeSpec)).toBe(true);

    const result = await getRuntimeDiagnostics('  ping-test  ', fakeSpec);
    expect(getRuntimeDiagnosticsMock).toHaveBeenCalledWith('ping-test');
    expect(result.model).toBe('SM-S931B');
    expect(result.echo).toBe('ping-test');
  });

  it('passes undefined when echo is blank', async () => {
    const getRuntimeDiagnosticsMock = jest.fn().mockResolvedValue({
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
      runtimeTimestampMs: 42,
    });

    const fakeSpec: NativeDiagnosticsSpec = {
      getRuntimeDiagnostics: getRuntimeDiagnosticsMock,
      getConstants: () => ({}),
    };

    const result = await getRuntimeDiagnostics('   ', fakeSpec);
    expect(getRuntimeDiagnosticsMock).toHaveBeenCalledWith(undefined);
    expect(result.echo).toBeUndefined();
  });

  it('throws NativeBridgeUnavailableError when native module is null', async () => {
    expect(isNativeDiagnosticsAvailable(null)).toBe(false);

    await expect(getRuntimeDiagnostics('ping', null)).rejects.toThrow(
      NativeBridgeUnavailableError,
    );
  });
});
