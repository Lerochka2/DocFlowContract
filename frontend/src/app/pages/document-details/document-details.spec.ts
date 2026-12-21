import { describe, expect, it, vi } from 'vitest';
import { DocumentDetails } from './document-details';
import { of } from 'rxjs';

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
      riskAnalysisComponent: { invalidateForNewVersion },
      changeDetectorRef: { markForCheck: vi.fn() }
    });

    details.onDocumentVersionUploaded();

    expect(details.requestedRiskPage).toBeNull();
    expect(invalidateForNewVersion).toHaveBeenCalledOnce();
  });
});
