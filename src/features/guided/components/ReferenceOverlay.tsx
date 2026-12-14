import React from 'react';
import { Image, StyleSheet, View } from 'react-native';
import type { GuidedReference } from '../../../native';
import { resolveOverlayImageUri } from '../guidanceCopy';
import type { OverlayDisplayMode, OverlayTransform } from '../types';

export type ReferenceOverlayProps = {
  reference: GuidedReference | null | undefined;
  mode: OverlayDisplayMode;
  transform: OverlayTransform;
  testID?: string;
};

/**
 * Translucent reference image rendered above the native camera preview. Supports full-photo and
 * person-only cutout PNG sources with opacity, scale, rotation, and X/Y offset transforms.
 */
export function ReferenceOverlay({
  reference,
  mode,
  transform,
  testID = 'guided-reference-overlay',
}: ReferenceOverlayProps): React.JSX.Element | null {
  const { uri, isCutout } = resolveOverlayImageUri(reference, mode);
  if (!reference || !uri) {
    return null;
  }

  return (
    <View testID={testID} pointerEvents="none" style={StyleSheet.absoluteFill}>
      <Image
        testID="guided-reference-overlay-image"
        accessibilityLabel={
          isCutout ? 'Person-only reference overlay' : 'Full reference overlay'
        }
        source={{ uri }}
        resizeMode="contain"
        style={[
          styles.image,
          {
            opacity: transform.opacity,
            transform: [
              { translateX: transform.offsetX },
              { translateY: transform.offsetY },
              { rotate: `${transform.rotationDegrees}deg` },
              { scale: transform.scale },
            ],
          },
        ]}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  image: {
    width: '100%',
    height: '100%',
  },
});
