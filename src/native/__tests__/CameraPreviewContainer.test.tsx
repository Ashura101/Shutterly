import React from 'react';
import ReactTestRenderer from 'react-test-renderer';
import { CameraPreviewContainer } from '../CameraPreviewContainer';

describe('CameraPreviewContainer Fabric wrapper', () => {
  it('smoke-renders native ShutterlyCameraPreview with expected props', async () => {
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;

    await ReactTestRenderer.act(() => {
      renderer = ReactTestRenderer.create(
        <CameraPreviewContainer
          testID="preview-container"
          overlayLabel="Preview Ready"
          isActive={false}
          resizeMode="contain"
        />,
      );
    });

    const host = renderer?.root.findByType('ShutterlyCameraPreview' as never);
    expect(host).toBeDefined();
    expect(host?.props.testID).toBe('preview-container');
    expect(host?.props.overlayLabel).toBe('Preview Ready');
    expect(host?.props.isActive).toBe(false);
    expect(host?.props.resizeMode).toBe('contain');
    expect(host?.props.implementationMode).toBe('performance');
    expect(host?.props.aspectRatio).toBe('full');
  });

  it('forwards compatible implementationMode and explicit aspectRatio when provided', async () => {
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;

    await ReactTestRenderer.act(() => {
      renderer = ReactTestRenderer.create(
        <CameraPreviewContainer
          testID="preview-compatible"
          isActive={true}
          implementationMode="compatible"
          aspectRatio="4:3"
        />,
      );
    });

    const host = renderer?.root.findByType('ShutterlyCameraPreview' as never);
    expect(host?.props.isActive).toBe(true);
    expect(host?.props.implementationMode).toBe('compatible');
    expect(host?.props.aspectRatio).toBe('4:3');
  });
});
