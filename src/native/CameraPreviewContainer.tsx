import React from 'react';
import { StyleSheet, type StyleProp, type ViewStyle } from 'react-native';
import CameraPreviewContainerNativeComponent from './specs/CameraPreviewContainerNativeComponent';

export type CameraPreviewResizeMode = 'cover' | 'contain';
export type CameraPreviewImplementationMode = 'performance' | 'compatible';
export type CameraPreviewAspectRatio = 'full' | '4:3' | '16:9' | '1:1';

export type CameraPreviewContainerProps = {
  overlayLabel?: string;
  isActive?: boolean;
  resizeMode?: CameraPreviewResizeMode;
  implementationMode?: CameraPreviewImplementationMode;
  aspectRatio?: CameraPreviewAspectRatio;
  style?: StyleProp<ViewStyle>;
  children?: React.ReactNode;
  testID?: string;
};

export function CameraPreviewContainer({
  overlayLabel,
  isActive = false,
  resizeMode = 'cover',
  implementationMode = 'performance',
  aspectRatio = 'full',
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
      implementationMode={implementationMode}
      aspectRatio={aspectRatio}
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
