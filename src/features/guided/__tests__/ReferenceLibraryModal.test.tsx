import React from 'react';
import ReactTestRenderer from 'react-test-renderer';
import type { GuidedReference } from '../../../native';
import { ReferenceLibraryModal } from '../components/ReferenceLibraryModal';

function buildReference(
  overrides: Partial<GuidedReference> = {},
): GuidedReference {
  return {
    id: 'ref_ready',
    title: 'Golden Hour',
    imageUri: 'file:///managed/ref_ready/source.jpg',
    thumbnailUri: 'file:///managed/ref_ready/thumb.jpg',
    widthPx: 1200,
    heightPx: 1600,
    aspectRatio: 0.75,
    tags: ['portrait'],
    analysisState: 'READY',
    signature: {
      schemaVersion: 1,
      confidence: 0.91,
      landmarkCount: 33,
      personMaskUri: 'file:///managed/ref_ready/person_mask.png',
    },
    createdAtMs: 1,
    updatedAtMs: 2,
    ...overrides,
  };
}

describe('ReferenceLibraryModal', () => {
  it('renders pose readiness, thumbnails, and import/prepare/select/rename/delete actions', async () => {
    const ready = buildReference();
    const pending = buildReference({
      id: 'ref_pending',
      title: 'Rooftop Jump',
      analysisState: 'PENDING',
      signature: undefined,
    });
    const onImport = jest.fn();
    const onSelect = jest.fn();
    const onPrepare = jest.fn();
    const onRename = jest.fn();
    const onDelete = jest.fn();
    const onClose = jest.fn();

    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <ReferenceLibraryModal
          visible
          references={[ready, pending]}
          activeReferenceId="ref_ready"
          sessionActive
          isLoading={false}
          isImporting={false}
          preparingReferenceId={null}
          errorMessage={null}
          onClose={onClose}
          onImport={onImport}
          onSelect={onSelect}
          onPrepare={onPrepare}
          onRename={onRename}
          onDelete={onDelete}
        />,
      );
    });

    expect(
      renderer?.root.findByProps({
        testID: 'guided-reference-thumbnail-ref_ready',
      }).props.source,
    ).toEqual({ uri: 'file:///managed/ref_ready/thumb.jpg' });
    expect(
      renderer?.root.findByProps({
        testID: 'guided-reference-active-badge-ref_ready',
      }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-status-ref_ready' })
        .props.label,
    ).toBe('Pose Ready');
    expect(
      renderer?.root.findByProps({
        testID: 'guided-reference-status-ref_pending',
      }).props.label,
    ).toBe('Needs Analysis');
    expect(
      renderer?.root.findAllByProps({
        testID: 'guided-reference-prepare-ref_ready',
      }),
    ).toHaveLength(0);
    expect(
      renderer?.root.findByProps({
        testID: 'guided-reference-prepare-ref_pending',
      }),
    ).toBeDefined();

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-reference-import-button' })
        .props.onPress();
      renderer?.root
        .findByProps({ testID: 'guided-reference-prepare-ref_pending' })
        .props.onPress();
      renderer?.root
        .findByProps({ testID: 'guided-reference-select-ref_ready' })
        .props.onPress();
      renderer?.root
        .findByProps({ testID: 'guided-reference-delete-ref_pending' })
        .props.onPress();
    });
    expect(onImport).toHaveBeenCalledTimes(1);
    expect(onPrepare).toHaveBeenCalledWith('ref_pending');
    expect(onSelect).toHaveBeenCalledWith('ref_ready');
    expect(onDelete).toHaveBeenCalledWith('ref_pending');

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-reference-rename-ref_ready' })
        .props.onPress();
    });
    const input = renderer?.root.findByProps({
      testID: 'guided-reference-rename-input-ref_ready',
    });
    await ReactTestRenderer.act(async () => {
      input?.props.onChangeText('  Sunset Portrait  ');
    });
    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-reference-rename-save-ref_ready' })
        .props.onPress();
    });
    expect(onRename).toHaveBeenCalledWith('ref_ready', 'Sunset Portrait');

    await ReactTestRenderer.act(async () => {
      renderer?.root
        .findByProps({ testID: 'guided-reference-library-close' })
        .props.onPress();
    });
    expect(onClose).toHaveBeenCalledTimes(1);

    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });

  it('shows an empty state and error banner when the library has no references', async () => {
    let renderer: ReactTestRenderer.ReactTestRenderer | undefined;
    await ReactTestRenderer.act(async () => {
      renderer = ReactTestRenderer.create(
        <ReferenceLibraryModal
          visible
          references={[]}
          activeReferenceId={null}
          sessionActive={false}
          isLoading={false}
          isImporting
          preparingReferenceId={null}
          errorMessage="Picker failed"
          onClose={jest.fn()}
          onImport={jest.fn()}
          onSelect={jest.fn()}
          onPrepare={jest.fn()}
          onRename={jest.fn()}
          onDelete={jest.fn()}
        />,
      );
    });
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-empty-state' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-error-banner' }),
    ).toBeDefined();
    expect(
      renderer?.root.findByProps({ testID: 'guided-reference-import-button' })
        .props.disabled,
    ).toBe(true);
    await ReactTestRenderer.act(async () => {
      renderer?.unmount();
    });
  });
});
