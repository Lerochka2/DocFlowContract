import { of, Subject } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { Documents } from './documents';

describe('Document list filters', () => {
  it('opens the matching PDF page from a content-search result', () => {
    const navigate = vi.fn();
    const documents = Object.create(Documents.prototype) as Documents;
    Object.assign(documents, { deleting: false, router: { navigate } });

    documents.openDocument(42, 2);

    expect(navigate).toHaveBeenCalledWith(['/documents', 42], { queryParams: { page: 2 } });
  });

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

describe('Document batch selection', () => {
  it('submits two PDFs as one persisted server batch', () => {
    const createDocumentBatch = vi.fn(() => of({
      id: 17, createdAt: '2026-12-27T10:00:00', completed: 0, total: 2,
      items: [
        { id: 1, name: 'first.pdf', documentId: 1, status: 'QUEUED', attempts: 0, message: 'Ожидает AI-анализа' },
        { id: 2, name: 'same.pdf', documentId: 2, status: 'QUEUED', attempts: 0, message: 'Ожидает AI-анализа' }
      ]
    }));
    const documents = Object.create(Documents.prototype) as Documents;
    Object.assign(documents, {
      workspaceService: { createDocumentBatch },
      authService: { getCurrentUser: () => ({ role: 'DOCUMENT_OPERATOR' }) },
      changeDetectorRef: { markForCheck: vi.fn() },
      loadDocuments: vi.fn(),
      startBatchPolling: vi.fn(),
      batch: null,
      recentBatches: []
    });
    const input = { files: [
      new File(['%PDF-1.7'], 'first.pdf', { type: 'application/pdf' }),
      new File(['%PDF-1.7'], 'same.pdf', { type: 'application/pdf' })
    ], value: 'selected' };

    documents.onFileSelected({ target: input } as unknown as Event);

    expect(createDocumentBatch).toHaveBeenCalledOnce();
    expect(documents.batch?.id).toBe(17);
    expect(input.value).toBe('');
  });

  it('restores the latest server batch after returning to the page', () => {
    const batch = { id: 17, createdAt: '2026-12-27T10:00:00', completed: 1, total: 2,
      items: [{ id: 1, name: 'first.pdf', documentId: 1, status: 'READY', attempts: 1, message: 'Анализ завершён' }] };
    const documents = Object.create(Documents.prototype) as Documents;
    Object.assign(documents, {
      workspaceService: { getRecentDocumentBatches: vi.fn(() => of([batch])) },
      authService: { getCurrentUser: () => ({ role: 'DOCUMENT_OPERATOR' }) },
      changeDetectorRef: { markForCheck: vi.fn() },
      startBatchPolling: vi.fn(), loadDocuments: vi.fn(), batch: null
    });

    documents.ngOnInit();

    expect(documents.batch?.id).toBe(17);
  });

  it('does not replace a newly submitted batch with a late history response', () => {
    const history = new Subject<any[]>();
    const documents = Object.create(Documents.prototype) as Documents;
    Object.assign(documents, {
      workspaceService: { getRecentDocumentBatches: () => history.asObservable() },
      changeDetectorRef: { markForCheck: vi.fn() },
      startBatchPolling: vi.fn(), batch: null, recentBatches: []
    });
    (documents as any).restoreRecentBatch();
    documents.batch = { id: 29, createdAt: '', completed: 0, total: 2, items: [] };

    history.next([{ id: 17, createdAt: '', completed: 2, total: 2, items: [] }]);

    expect(documents.batch.id).toBe(29);
  });

  it('rejects more than ten files before sending anything', () => {
    const uploadDocument = vi.fn();
    const documents = Object.create(Documents.prototype) as Documents;
    Object.assign(documents, {
      workspaceService: { uploadDocument },
      authService: { getCurrentUser: () => ({ role: 'DOCUMENT_OPERATOR' }) },
      changeDetectorRef: { markForCheck: vi.fn() }
    });
    const input = { files: Array.from({ length: 11 }, (_, index) =>
      new File(['%PDF-1.7'], `${index}.pdf`)), value: 'selected' };

    documents.onFileSelected({ target: input } as unknown as Event);

    expect(uploadDocument).not.toHaveBeenCalled();
    expect(documents.uploadErrorMessage).toContain('10 PDF');
  });

  it('clears an old batch report when a single PDF is selected', () => {
    const documents = Object.create(Documents.prototype) as Documents;
    const uploadAndAnalyze = vi.fn();
    Object.assign(documents, {
      authService: { getCurrentUser: () => ({ role: 'DOCUMENT_OPERATOR' }) },
      changeDetectorRef: { markForCheck: vi.fn() },
      uploadAndAnalyze,
      batch: { id: 1, completed: 2, total: 2, items: [] }
    });
    const input = { files: [new File(['%PDF-1.7'], 'new.pdf')], value: 'selected' };

    documents.onFileSelected({ target: input } as unknown as Event);

    expect(uploadAndAnalyze).toHaveBeenCalledOnce();
    expect(documents.batch).toBeNull();
  });
});
