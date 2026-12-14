import { useCallback, useState } from 'react';
import {
  applyOverlayDrag,
  applyOverlayPinch,
  normalizeOverlayTransform,
  oppositeOverlayMode,
  resetOverlayTransform,
  rotateOverlayByQuarterTurn,
  updateOverlayTransform,
} from './guidedGeometry';
import type {
  OverlayDisplayMode,
  OverlayTransform,
  OverlayTransformPatch,
} from './types';

export type GuidedOverlayController = {
  transform: OverlayTransform;
  mode: OverlayDisplayMode;
  setMode: (mode: OverlayDisplayMode) => void;
  toggleMode: () => void;
  updateTransform: (patch: OverlayTransformPatch) => void;
  setTransform: (transform: OverlayTransform) => void;
  resetTransform: () => void;
  rotateQuarterTurn: (direction?: 1 | -1) => void;
  pinch: (
    base: OverlayTransform,
    startDistance: number,
    currentDistance: number,
    startAngleDegrees: number,
    currentAngleDegrees: number,
  ) => void;
  drag: (base: OverlayTransform, dx: number, dy: number) => void;
};

export function useGuidedOverlay(
  initial?: Partial<OverlayTransform>,
): GuidedOverlayController {
  const [transform, setTransformState] = useState<OverlayTransform>(() =>
    normalizeOverlayTransform(initial),
  );
  const [mode, setMode] = useState<OverlayDisplayMode>('FULL');

  const setTransform = useCallback((next: OverlayTransform) => {
    setTransformState(normalizeOverlayTransform(next));
  }, []);

  const updateTransform = useCallback((patch: OverlayTransformPatch) => {
    setTransformState(prev => updateOverlayTransform(prev, patch));
  }, []);

  const resetTransform = useCallback(() => {
    setTransformState(resetOverlayTransform());
  }, []);

  const rotateQuarterTurn = useCallback((direction: 1 | -1 = 1) => {
    setTransformState(prev => rotateOverlayByQuarterTurn(prev, direction));
  }, []);

  const toggleMode = useCallback(() => {
    setMode(prev => oppositeOverlayMode(prev));
  }, []);

  const pinch = useCallback(
    (
      base: OverlayTransform,
      startDistance: number,
      currentDistance: number,
      startAngleDegrees: number,
      currentAngleDegrees: number,
    ) => {
      setTransformState(
        applyOverlayPinch(
          base,
          startDistance,
          currentDistance,
          startAngleDegrees,
          currentAngleDegrees,
        ),
      );
    },
    [],
  );

  const drag = useCallback(
    (base: OverlayTransform, dx: number, dy: number) => {
      setTransformState(applyOverlayDrag(base, dx, dy));
    },
    [],
  );

  return {
    transform,
    mode,
    setMode,
    toggleMode,
    updateTransform,
    setTransform,
    resetTransform,
    rotateQuarterTurn,
    pinch,
    drag,
  };
}
