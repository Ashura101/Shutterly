import React from 'react';
import { StyleSheet, type StyleProp, type ViewStyle } from 'react-native';
import CameraPreviewContainerNativeComponent from './specs/CameraPreviewContainerNativeComponent';

export type CameraPreviewResizeMode = 'cover' | 'contain';

export type CameraPreviewContainerProps = {
  overlayLabel?: string;
  isActive?: boolean;
  resizeMode?: CameraPreviewResizeMode;
  style?: StyleProp<ViewStyle>;
  children?: React.ReactNode;
  testID?: string;
};

export function CameraPreviewContainer({
  overlayLabel,
  isActive = false,
  resizeMode = 'cover',
  style,
  children,
  testID,
}: CameraPreviewContainerProps): React.JSX.Element {
  return (
    <CameraPreviewContainerNativeComponent
      testID={testID}
      overlayLabel={overlayLabel}
      isActive={isActive}
      resizeMode={resizeMode}
      style={[styles.container, style]}>
      {children}
    </CameraPreviewContainerNativeComponent>
  );
}

const styles = StyleSheet.create({
  container: {
    backgroundColor: '#0B0D10',
  },
});
