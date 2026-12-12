import {
  codegenNativeComponent,
  type CodegenTypes,
  type HostComponent,
  type ViewProps,
} from 'react-native';

export interface NativeProps extends ViewProps {
  overlayLabel?: string;
  isActive?: CodegenTypes.WithDefault<boolean, false>;
  resizeMode?: CodegenTypes.WithDefault<'cover' | 'contain', 'cover'>;
  implementationMode?: CodegenTypes.WithDefault<
    'performance' | 'compatible',
    'performance'
  >;
  aspectRatio?: string;
}

export default codegenNativeComponent<NativeProps>(
  'ShutterlyCameraPreview',
) as HostComponent<NativeProps>;
