import {
  applyOverlayDrag,
  applyOverlayPinch,
  clampOverlayOffset,
  clampOverlayOpacity,
  clampOverlayRotation,
  clampOverlayScale,
  computeTouchAngleDegrees,
  computeTouchDistance,
  DEFAULT_OVERLAY_TRANSFORM,
  formatCompareSplitPercent,
  formatOverlayDegrees,
  formatOverlayOffset,
  formatOverlayPercent,
  formatOverlayScale,
  normalizeOverlayTransform,
  oppositeOverlayMode,
  resetOverlayTransform,
  rotateOverlayByQuarterTurn,
  updateOverlayTransform,
} from '../guidedGeometry';
import {
  describeAutoCaptureState,
  describeDistanceCue,
  describeGuidanceCues,
  describeHorizontalCue,
  describePoseCorrection,
  describeReferenceAnalysisState,
  describeReferenceReadiness,
  describeVerticalCue,
  formatConfidencePercent,
  formatMatchScorePercent,
  isCountdownActive,
  resolveOverlayImageUri,
} from '../guidanceCopy';
import type { GuidedReference } from '../../../native';

function sampleReference(
  overrides: Partial<GuidedReference> = {},
): GuidedReference {
  return {
    id: 'ref_1',
    title: 'Studio Light',
    imageUri: 'file:///managed/ref_1/source.jpg',
    thumbnailUri: 'file:///managed/ref_1/thumb.jpg',
    widthPx: 1200,
    heightPx: 1600,
    aspectRatio: 0.75,
    tags: [],
    analysisState: 'READY',
    signature: {
      schemaVersion: 1,
      confidence: 0.9,
      landmarkCount: 33,
      personMaskUri: 'file:///managed/ref_1/person_mask.png',
    },
    createdAtMs: 1,
    updatedAtMs: 2,
    ...overrides,
  };
}

describe('guided overlay geometry', () => {
  it('clamps opacity, scale, rotation, and offsets into supported ranges', () => {
    expect(clampOverlayOpacity(-1)).toBe(0.1);
    expect(clampOverlayOpacity(2)).toBe(1);
    expect(clampOverlayScale(0.1)).toBe(0.4);
    expect(clampOverlayScale(9)).toBe(3);
    expect(clampOverlayRotation(-400)).toBe(-180);
    expect(clampOverlayRotation(400)).toBe(180);
    expect(clampOverlayOffset(-1000)).toBe(-240);
    expect(clampOverlayOffset(1000)).toBe(240);
    expect(normalizeOverlayTransform({ opacity: 0.8, scale: 1.4 })).toEqual({
      ...DEFAULT_OVERLAY_TRANSFORM,
      opacity: 0.8,
      scale: 1.4,
    });
  });

  it('applies transform patches, resets, and quarter turns without drift', () => {
    const initial = resetOverlayTransform();
    expect(initial).toEqual(DEFAULT_OVERLAY_TRANSFORM);

    const patched = updateOverlayTransform(initial, {
      opacity: 0.75,
      offsetX: 40,
      offsetY: -20,
      rotationDegrees: 30,
    });
    expect(patched).toMatchObject({
      opacity: 0.75,
      offsetX: 40,
      offsetY: -20,
      rotationDegrees: 30,
    });

    expect(rotateOverlayByQuarterTurn(patched, 1).rotationDegrees).toBe(120);
    expect(
      rotateOverlayByQuarterTurn({ ...patched, rotationDegrees: 120 }, 1)
        .rotationDegrees,
    ).toBe(-150);
    expect(
      rotateOverlayByQuarterTurn({ ...patched, rotationDegrees: -170 }, -1)
        .rotationDegrees,
    ).toBe(100);
  });

  it('computes pinch scale/rotation and drag translation with clamping', () => {
    const base = { ...DEFAULT_OVERLAY_TRANSFORM, scale: 1, opacity: 0.6 };
    expect(
      computeTouchDistance(0, 0, 3, 4),
    ).toBeCloseTo(5);
    expect(
      computeTouchDistance(Number.NaN, 0, 3, 4),
    ).toBe(0);
    expect(computeTouchAngleDegrees(0, 0, 0, 10)).toBeCloseTo(90);

    const pinched = applyOverlayPinch(base, 100, 150, 0, 45);
    expect(pinched.scale).toBeCloseTo(1.5);
    expect(pinched.rotationDegrees).toBe(45);

    const clampedPinch = applyOverlayPinch(base, 100, 1000, 0, 400);
    expect(clampedPinch.scale).toBe(3);
    expect(clampedPinch.rotationDegrees).toBe(180);

    const dragged = applyOverlayDrag(base, 50, -30);
    expect(dragged.offsetX).toBe(50);
    expect(dragged.offsetY).toBe(-30);

    const clampedDrag = applyOverlayDrag(base, 900, -900);
    expect(clampedDrag.offsetX).toBe(240);
    expect(clampedDrag.offsetY).toBe(-240);
  });

  it('toggles overlay mode and formats transform labels', () => {
    expect(oppositeOverlayMode('FULL')).toBe('CUTOUT');
    expect(oppositeOverlayMode('CUTOUT')).toBe('FULL');
    expect(formatOverlayPercent(0.55)).toBe('55%');
    expect(formatOverlayScale(1.25)).toBe('1.25×');
    expect(formatOverlayDegrees(-45)).toBe('-45°');
    expect(formatOverlayOffset(12)).toBe('+12px');
    expect(formatOverlayOffset(-8)).toBe('-8px');
    expect(formatCompareSplitPercent(0.333)).toBe('33%');
  });
});

describe('guided guidance copy and overlay source resolution', () => {
  it('describes cues, pose hints, auto-capture states, and countdowns', () => {
    expect(describeDistanceCue('MOVE_CLOSER')).toMatchObject({
      value: 'Move closer',
      tone: 'adjust',
    });
    expect(describeDistanceCue('GOOD')).toMatchObject({ tone: 'good' });
    expect(describeDistanceCue('UNKNOWN')).toMatchObject({ tone: 'idle' });
    expect(describeHorizontalCue('MOVE_LEFT').value).toBe('Move left');
    expect(describeHorizontalCue('CENTERED').tone).toBe('good');
    expect(describeVerticalCue('MOVE_UP').value).toBe('Move up');
    expect(describeVerticalCue('CENTERED').value).toBe('Height good');

    expect(describeGuidanceCues(null).map(cue => cue.tone)).toEqual([
      'idle',
      'idle',
      'idle',
    ]);
    const guidance = {
      sessionId: 's',
      referenceId: 'r',
      timestampMs: 10,
      overallScore: 0.9,
      confidence: 0.8,
      distanceCue: 'GOOD' as const,
      horizontalCue: 'MOVE_RIGHT' as const,
      verticalCue: 'MOVE_DOWN' as const,
      poseCorrectionHint: 'Lower your left arm',
      countdownSeconds: 2,
      autoCaptureState: 'COUNTDOWN' as const,
    };
    expect(describeGuidanceCues(guidance).map(cue => cue.value)).toEqual([
      'Distance good',
      'Move right',
      'Move down',
    ]);
    expect(describePoseCorrection(null)).toBe('Waiting for live pose…');
    expect(
      describePoseCorrection({
        ...guidance,
        overallScore: 0,
        confidence: 0.47,
        distanceCue: 'UNKNOWN',
        horizontalCue: 'UNKNOWN',
        verticalCue: 'UNKNOWN',
        poseCorrectionHint: undefined,
      }),
    ).toBe('Align full torso in frame…');
    expect(describePoseCorrection({ ...guidance, poseCorrectionHint: '' })).toBe(
      'Pose matches reference',
    );
    expect(describePoseCorrection(guidance)).toBe('Lower your left arm');
    expect(isCountdownActive(guidance)).toBe(true);
    expect(isCountdownActive({ ...guidance, autoCaptureState: 'ALIGNING', countdownSeconds: undefined })).toBe(false);

    expect(describeAutoCaptureState('DISABLED', false)).toBe(
      'Auto-capture off',
    );
    expect(describeAutoCaptureState('SEARCHING', true)).toBe(
      'Searching for subject…',
    );
    expect(describeAutoCaptureState('ALIGNING', true)).toBe('Aligning pose…');
    expect(describeAutoCaptureState('COUNTDOWN', true)).toBe(
      'Hold still — capturing',
    );
    expect(describeAutoCaptureState('COOLDOWN', true)).toBe(
      'Captured — stabilizing',
    );
    expect(formatMatchScorePercent(0.876)).toBe('88%');
    expect(formatConfidencePercent(0.5)).toBe('50%');
  });

  it('describes reference analysis states and resolves full/cutout overlay sources', () => {
    expect(describeReferenceAnalysisState('READY')).toMatchObject({
      label: 'Pose Ready',
      tone: 'success',
    });
    expect(describeReferenceAnalysisState('PENDING').tone).toBe('accent');
    expect(describeReferenceAnalysisState('UNSUPPORTED').tone).toBe('danger');
    expect(describeReferenceAnalysisState('FAILED').label).toBe(
      'Analysis Failed',
    );
    expect(describeReferenceReadiness(undefined)).toBe('No reference selected');
    expect(describeReferenceReadiness(sampleReference())).toBe(
      'Pose ready • 90% confidence',
    );
    expect(
      describeReferenceReadiness(
        sampleReference({ analysisState: 'PENDING', signature: undefined }),
      ),
    ).toBe('Needs Analysis');

    expect(resolveOverlayImageUri(sampleReference(), 'FULL')).toEqual({
      uri: 'file:///managed/ref_1/source.jpg',
      isCutout: false,
      cutoutAvailable: true,
    });
    expect(resolveOverlayImageUri(sampleReference(), 'CUTOUT')).toEqual({
      uri: 'file:///managed/ref_1/person_mask.png',
      isCutout: true,
      cutoutAvailable: true,
    });
    expect(
      resolveOverlayImageUri(
        sampleReference({
          analysisState: 'PENDING',
          signature: undefined,
        }),
        'CUTOUT',
      ),
    ).toEqual({
      uri: 'file:///managed/ref_1/source.jpg',
      isCutout: false,
      cutoutAvailable: false,
    });
  });
});
