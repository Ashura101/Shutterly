import React from 'react';
import ReactTestRenderer from 'react-test-renderer';
import type {
  GuidedAttempt,
  GuidedReference,
  GuidedSession,
} from '../../../native';
import { SessionCompareModal } from '../components/SessionCompareModal';

const reference: GuidedReference = {
  id: 'ref_1',
  title: 'Golden Hour',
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
};

function buildAttempt(overrides: Partial<GuidedAttempt> = {}): GuidedAttempt {
  return {
    attemptId: 'attempt_1',
    mediaUri: 'content://media/attempt_1',
    capturedAtMs: 1000,
    matchScore: 0.82,
    autoCaptured: false,
    lensFacing: 'BACK',
    ...overrides,
  };
}

const session: GuidedSession = {
  id: 'session_1',
  title: 'Rooftop Shoot',
  referenceIds: ['ref_1'],
  activeReferenceId: 'ref_1',
  attempts: [
    buildAttempt(),
    buildAttempt({
      attemptId: 'attempt_2',
      mediaUri: 'content://media/attempt_2',
      matchScore: 0.93,
      autoCaptured: true,
      lensFacing: 'FRONT',
    }),
  ],
  status: 'COMPLETED',
  startedAtMs: 100,
  updatedAtMs: 2000,
  completedAtMs: 2000,
};

describe('SessionCompareModal', () => {
  it('compares reference and attempts with split reveal, navigation, and side-by-side mode', async () => {
    const attempts = session.attempts;
    const onClose = jest.fn();
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <SessionCompareModal
          visible
          reference={reference}
          session={session}
          attempts={attempts}
          onClose={onClose}
        />,
      );
    });

    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-attempt-label' })
        .props.children,
    ).toBe('Attempt 2 of 2');
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-score-badge' }).props
        .label,
    ).toBe('Match 93%');
    expect(
      renderer?.root.findByProps({
        testID: 'guided-compare-capture-mode-badge',
      }).props.label,
    ).toBe('Auto capture');
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-lens-badge' }).props
        .label,
    ).toBe('Front lens');

    const splitView = renderer?.root.findByProps({
      testID: 'guided-compare-split-view',
    });
    expect(splitView?.props.onResponderTerminationRequest()).toBe(false);
    await ReactTestRenderer.act(async () => {
      splitView?.props.onLayout({
        nativeEvent: { layout: { width: 300, height: 300 } },
      });
    });

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-compare-prev-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-attempt-label' })
        .props.children,
    ).toBe('Attempt 1 of 2');
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-score-badge' }).props
        .label,
    ).toBe('Match 82%');
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-lens-badge' }).props
        .label,
    ).toBe('Rear lens');
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-prev-button' }).props
        .disabled,
    ).toBe(true);

    const splitSliderTrack = renderer?.root.findByProps({
      testID: 'guided-compare-split-slider-track',
    });
    await ReactTestRenderer.act(async () => {
      splitSliderTrack?.props.onLayout({
        nativeEvent: { layout: { width: 200, height: 34 } },
      });
    });
    const touchEvt = {
      nativeEvent: { locationX: 180, locationY: 12, touches: [] },
      touchHistory: {
        touchBank: [],
        numberActiveTouches: 0,
        indexOfSingleActiveTouch: 0,
        mostRecentTimeStamp: Date.now(),
      },
    };
    await ReactTestRenderer.act(async () => {
      splitSliderTrack?.props.onResponderGrant(touchEvt);
      splitSliderTrack?.props.onResponderRelease(touchEvt);
    });
    const clip = renderer?.root.findByProps({ testID: 'guided-compare-clip' });
    expect(clip?.props.style).toEqual(
      expect.arrayContaining([expect.objectContaining({ width: '85%' })]),
    );

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-compare-mode-side-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-side-view' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({
        testID: 'guided-compare-reference-pane',
      }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-attempt-pane' }),
    ).toBeDefined();
    expect(
      renderer?.root
        .findByProps({ testID: 'guided-compare-reference-image' })
        .props.source,
    ).toEqual({ uri: reference.imageUri });
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-attempt-image' })
        .props.source,
    ).toEqual({ uri: 'content://media/attempt_1' });

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-compare-mode-split-button' })
        .props.onPress();
      renderer?.root
        .findByProps({ testID: 'guided-compare-next-button' })
        .props.onPress();
      renderer?.root
        .findByProps({ testID: 'guided-compare-close' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-split-view' }),
    ).toBeDefined();
    expect(onClose).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('shows an empty state when the session has no attempts yet', async () => {
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <SessionCompareModal
          visible
          reference={reference}
          session={{ ...session, attempts: [] }}
          attempts={[]}
          onClose={jest.fn()}
        />,
      );
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-empty' }),
    ).toBeDefined();
    expect(
      renderer?.root.findAllByProps({ testID: 'guided-compare-side-view' }),
    ).toHaveLength(0);
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('resolves each attempt against its own reference in the full-size compare view', async () => {
    const secondReference: GuidedReference = {
      ...reference,
      id: 'ref_2',
      title: 'Window Light',
      imageUri: 'file:///managed/ref_2/full.jpg',
      thumbnailUri: 'file:///managed/ref_2/thumb.jpg',
    };
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <SessionCompareModal
          visible
          reference={reference}
          references={[reference, secondReference]}
          session={session}
          attempts={[
            buildAttempt({ referenceId: 'ref_2' }),
            buildAttempt({
              attemptId: 'attempt_2',
              mediaUri: 'content://media/attempt_2',
              referenceId: 'ref_1',
            }),
          ]}
          onClose={jest.fn()}
        />,
      );
    });
    // Modal opens on the latest attempt, which belongs to ref_1.
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-reference-image' })
        .props.source,
    ).toEqual({ uri: reference.imageUri });

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-compare-prev-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-reference-image' })
        .props.source,
    ).toEqual({ uri: '/managed/ref_2/full.jpg'.replace('/managed', 'file:///managed') });

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-compare-mode-side-button' })
        .props.onPress();
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-compare-reference-pane' }),
    ).toBeDefined();
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });


  it('shows a placeholder when an attempt reference was deleted', async () => {
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <SessionCompareModal
          visible
          reference={reference}
          references={[]}
          session={session}
          attempts={[buildAttempt({ referenceId: 'ref_deleted' })]}
          onClose={jest.fn()}
        />,
      );
    });
    expect(
      renderer?.root.findAllByProps({
        testID: 'guided-compare-reference-image',
      }),
    ).toHaveLength(0);
    const textValues = renderer?.root
      .findAllByType('Text' as never)
      .map(node => node.props.children);
    expect(textValues).toContain('No reference selected');
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

});
