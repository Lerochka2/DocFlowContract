import { describe, expect, it, vi } from 'vitest';
import { DocumentDetails } from './document-details';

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
