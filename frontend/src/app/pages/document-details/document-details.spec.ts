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
