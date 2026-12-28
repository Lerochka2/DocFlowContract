import { describe, expect, it, vi } from 'vitest';
import { DocumentDetails } from './document-details';
import { of, Subject } from 'rxjs';

describe('Document decision validation', () => {
  it('does not reject a document without an explanation', () => {
    const decideDocument = vi.fn();
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    Object.assign(details, {
      documentId: 42,
      decisionComment: '   ',
      decidingDocument: false,
      workspaceService: { decideDocument },
      decisionErrorMessage: ''
    });
    Object.defineProperty(details, 'canMakeDocumentDecision', { value: true });

    details.submitDocumentDecision('REJECT');

    expect(decideDocument).not.toHaveBeenCalled();
    expect(details.decisionErrorMessage).toContain('Укажите комментарий');
  });
});

describe('Correction version confirmation', () => {
  it('transfers only selected suggestions', () => {
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    Object.assign(details, {
      correctionPreview: { metadataSuggestions: [
        { field: 'amount', label: 'Сумма', oldValue: null, newValue: '150000' },
        { field: 'currency', label: 'Валюта', oldValue: null, newValue: 'BYN' }
      ] },
      correctionSelectedSuggestionFields: new Set(['amount']),
      startMetadataEditing: vi.fn()
    });

    details.applySelectedCorrectionSuggestions();

    expect(details.startMetadataEditing).toHaveBeenCalledWith([
      { field: 'amount', label: 'Сумма', oldValue: null, newValue: '150000' }
    ]);
  });

  it('keeps unsaved form values when several suggestions are applied', () => {
    const getDocumentMetadata = vi.fn();
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    Object.assign(details, {
      documentId: 42,
      editingMetadata: true,
      metadataForm: { documentNumber: 'Ручная правка', amount: null, currency: null },
      correctionPreview: { fileId: 12, metadataSuggestions: [] },
      correctionMetadataReviewed: true,
      workspaceService: { getDocumentMetadata },
      changeDetectorRef: { markForCheck: vi.fn() }
    });
    Object.defineProperty(details, 'canEditMetadata', { value: true });

    details.startMetadataEditing([
      { field: 'amount', label: 'Сумма', oldValue: null, newValue: '150000' },
      { field: 'currency', label: 'Валюта', oldValue: null, newValue: 'BYN' }
    ]);

    expect(details.metadataForm).toMatchObject({
      documentNumber: 'Ручная правка', amount: 150000, currency: 'BYN'
    });
    expect(getDocumentMetadata).not.toHaveBeenCalled();
    expect(details.correctionMetadataReviewed).toBe(false);
    expect(details.correctionSuggestionsTransferred).toBe(true);
  });

  it('blocks resubmission while suggested metadata is in the unsaved form', () => {
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    Object.assign(details, {
      document: { documentType: 'CONTRACT', link: null },
      documentVersions: [{ currentVersion: true, fileId: 12 }],
      correctionPreview: { fileId: 12, requiresOcr: false },
      correctionSelectedType: 'CONTRACT',
      correctionMetadataReviewed: true,
      editingMetadata: true
    });

    expect(details.canConfirmCorrection).toBe(false);
  });

  it('explains incompatible document type and blocks resubmission', () => {
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    Object.assign(details, {
      document: { documentType: 'APPENDIX', link: { contractDocumentId: 8 } },
      documentVersions: [{ currentVersion: true, fileId: 12 }],
      correctionPreview: { fileId: 12, requiresOcr: false },
      correctionSelectedType: 'CONTRACT',
      correctionMetadataReviewed: true,
      editingMetadata: false
    });

    expect(details.correctionTypeLinkError).toContain('привязан');
    expect(details.canConfirmCorrection).toBe(false);
    details.correctionSelectedType = 'AMENDMENT_CHANGE';
    expect(details.correctionTypeLinkError).toBe('');
    expect(details.canConfirmCorrection).toBe(true);

    details.document = { documentType: 'CONTRACT', link: null } as typeof details.document;
    expect(details.correctionTypeLinkError).toContain('привяз');
    expect(details.canConfirmCorrection).toBe(false);
  });

  it('does not resubmit until the current PDF and metadata were checked', () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true);
    const resubmitDocumentForReview = vi.fn();
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    Object.assign(details, {
      documentId: 42,
      documentVersions: [{ currentVersion: true, fileId: 12 }],
      correctionPreview: null,
      correctionMetadataReviewed: false,
      correctionSelectedType: 'CONTRACT',
      resubmittingDocument: false,
      workspaceService: { resubmitDocumentForReview }
    });
    Object.defineProperty(details, 'canResubmitForReview', { value: true });
    Object.defineProperty(details, 'hasNewVersionForResubmit', { value: true });

    details.resubmitForReview();

    expect(resubmitDocumentForReview).not.toHaveBeenCalled();
    confirm.mockRestore();
  });

  it('resubmits the checked file with the selected type', () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true);
    const resubmitDocumentForReview = vi.fn().mockReturnValue(of('LINKED'));
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    Object.assign(details, {
      documentId: 42,
      documentVersions: [{ currentVersion: true, fileId: 12 }],
      correctionPreview: { fileId: 12, requiresOcr: false },
      correctionMetadataReviewed: true,
      correctionSelectedType: 'APPENDIX',
      resubmittingDocument: false,
      workspaceService: { resubmitDocumentForReview },
      refreshDocumentSummary: vi.fn(),
      changeDetectorRef: { markForCheck: vi.fn() }
    });
    Object.defineProperty(details, 'canResubmitForReview', { value: true });
    Object.defineProperty(details, 'hasNewVersionForResubmit', { value: true });

    details.resubmitForReview();

    expect(resubmitDocumentForReview).toHaveBeenCalledWith(42, {
      fileId: 12, documentType: 'APPENDIX', metadataReviewed: true
    });
    confirm.mockRestore();
  });
});

describe('Risk page navigation', () => {
  it('selects a valid PDF page from a search result URL', () => {
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    Object.assign(details, {
      route: { snapshot: {
        paramMap: { get: () => '42' },
        queryParamMap: { get: () => '3' }
      } },
      loadDocument: vi.fn()
    });

    details.ngOnInit();

    expect(details.requestedRiskPage).toBe(3);
    expect(details.loadDocument).toHaveBeenCalledOnce();
  });

  it('opens a new match page when the same document route is reused', () => {
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    const routePages = new Subject<{ get: (name: string) => string | null }>();
    const openRiskPage = vi.fn();
    Object.assign(details, {
      route: { snapshot: {
        paramMap: { get: () => '42' },
        queryParamMap: { get: () => '2' }
      }, queryParamMap: routePages.asObservable() },
      document: { documentId: 42 },
      openRiskPage,
      loadDocument: vi.fn()
    });

    details.ngOnInit();
    routePages.next({ get: () => '3' });

    expect(openRiskPage).toHaveBeenCalledWith(2);
    expect(openRiskPage).toHaveBeenCalledWith(3);
    expect(details.requestedRiskPage).toBe(3);
  });

  it('opens the source page in the embedded PDF and scrolls to preview', () => {
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    const bypassSecurityTrustResourceUrl = vi.fn((url: string) => url);
    const scrollIntoView = vi.fn();
    Object.assign(details, {
      previewObjectUrl: 'blob:contract-pdf', previewMimeType: 'application/pdf',
      sanitizer: { bypassSecurityTrustResourceUrl },
      previewPanel: { nativeElement: { scrollIntoView } },
      changeDetectorRef: { markForCheck: vi.fn() }
    });

    details.openRiskPage(3);

    expect(bypassSecurityTrustResourceUrl).toHaveBeenCalledWith('blob:contract-pdf#page=3');
    expect(scrollIntoView).toHaveBeenCalledOnce();
    expect(details.requestedRiskPage).toBe(3);
  });

  it('clears a previous risk page when a replacement PDF is uploaded', () => {
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    const invalidateForNewVersion = vi.fn();
    Object.assign(details, {
      requestedRiskPage: 3,
      correctionSelectedSuggestionFields: new Set(),
      riskAnalysisComponent: { invalidateForNewVersion },
      changeDetectorRef: { markForCheck: vi.fn() }
    });

    details.onDocumentVersionUploaded();

    expect(details.requestedRiskPage).toBeNull();
    expect(invalidateForNewVersion).toHaveBeenCalledOnce();
  });
});
