export type AppMode = 'CAMERA' | 'GUIDED';

export type AppModeOption = {
  id: AppMode;
  label: string;
  accessibilityLabel: string;
};

export const APP_MODES: ReadonlyArray<AppModeOption> = [
  {
    id: 'CAMERA',
    label: 'Camera',
    accessibilityLabel: 'Switch to Camera and Pro mode',
  },
  {
    id: 'GUIDED',
    label: 'Guided',
    accessibilityLabel: 'Switch to Guided Photography',
  },
];

export function getAppModeOption(mode: AppMode): AppModeOption {
  return APP_MODES.find(option => option.id === mode) ?? APP_MODES[0];
}
