import { of } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { Documents } from './documents';

describe('Document list filters', () => {
  it('clears all filters and previous selection before showing the full list', () => {
    const getDocuments = vi.fn(() => of([{
      documentId: 42,
      originalName: 'Договор.pdf',
      documentType: 'CONTRACT',
      status: 'VERIFIED'
    }]));
    const documents = Object.create(Documents.prototype) as Documents;
    Object.assign(documents, {
      workspaceService: { getDocuments },
      changeDetectorRef: { markForCheck: vi.fn() },
      query: 'старый запрос',
      selectedType: 'APPENDIX',
      selectedStatus: 'REVIEW_REQUIRED',
      selectedExpirationStatus: 'EXPIRED',
      selectedDocumentIds: new Set([7]),
      documents: []
    });

    documents.resetFilters();

    expect(getDocuments).toHaveBeenCalledWith('', '', '', '');
    expect(documents.documents.map(item => item.documentId)).toEqual([42]);
    expect(documents.selectedDocumentIds.size).toBe(0);
    expect(documents.loading).toBe(false);
  });
});
