import { describe, expect, it, vi } from 'vitest';
import { of } from 'rxjs';
import { ContractObligationsComponent } from './contract-obligations';

describe('Contract obligations', () => {
  it('does not confirm a proposed term without a checked calendar date', () => {
    const confirm = vi.fn();
    const component = Object.create(ContractObligationsComponent.prototype) as ContractObligationsComponent;
    Object.assign(component, {
      documentId: 42,
      canReview: true,
      savingId: null,
      obligations: [{ id: 1, sourceDocumentId: 42, status: 'PROPOSED', currentFile: true }],
      editedDates: { 1: '' },
      api: { confirm },
      errorMessage: ''
    });

    component.confirm(1);

    expect(confirm).not.toHaveBeenCalled();
    expect(component.errorMessage).toContain('дату');
  });

  it('passes selected replaced obligation explicitly on confirmation', () => {
    const confirm = vi.fn().mockReturnValue(of({}));
    const component = Object.create(ContractObligationsComponent.prototype) as ContractObligationsComponent;
    Object.assign(component, {
      documentId: 43,
      canReview: true,
      savingId: null,
      obligations: [{ id: 12, sourceDocumentId: 43, status: 'PROPOSED', currentFile: true,
        kind: 'PAYMENT' }],
      editedDates: { 12: '2027-04-01' },
      supersedesIds: { 12: 11 },
      api: { confirm, list: vi.fn().mockReturnValue(of([])) },
      changeDetectorRef: { markForCheck: vi.fn() },
      errorMessage: ''
    });

    component.confirm(12);

    expect(confirm).toHaveBeenCalledWith(43, 12,
      { dueDate: '2027-04-01', supersedesId: 11 });
  });
});
