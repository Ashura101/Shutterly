import type { TurboModule } from 'react-native';
import { TurboModuleRegistry } from 'react-native';

export type RuntimeDiagnosticsPayload = {
  platform: string;
  manufacturer: string;
  model: string;
  brand: string;
  device: string;
  sdkInt: number;
  osRelease: string;
  supportedAbis: ReadonlyArray<string>;
  appVersion: string;
  buildType: string;
  newArchEnabled: boolean;
  runtimeTimestampMs: number;
  echo?: string;
};

export interface Spec extends TurboModule {
  getRuntimeDiagnostics(echo?: string): Promise<RuntimeDiagnosticsPayload>;
}

export default TurboModuleRegistry.get<Spec>('NativeDiagnostics');
