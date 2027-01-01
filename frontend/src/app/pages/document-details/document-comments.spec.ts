import '@angular/compiler';
import { describe, expect, it, vi } from 'vitest';
import { of } from 'rxjs';
import { DocumentDetails } from './document-details';

describe('document discussion', () => {
  it('sends reply and page context with the new comment', () => {
    const addDocumentComment = vi.fn(() => of({
      id: 9, documentId: 42, userId: 1, userFullName: 'Author',
      comment: 'Review @lawyer', createdAt: '2026-12-31T12:00:00',
      parentCommentId: 5, pageNumber: 3
    }));
    const details = Object.create(DocumentDetails.prototype) as DocumentDetails;
    Object.assign(details, {
      documentId: 42,
      newComment: '  Review @lawyer  ',
      replyingToCommentId: 5,
      commentPageNumber: 3,
      documentComments: [],
      submittingComment: false,
      workspaceService: { addDocumentComment },
      changeDetectorRef: { markForCheck: vi.fn() },
      loadDocumentAudit: vi.fn()
    });

    details.addComment();
    expect(addDocumentComment).toHaveBeenCalledWith(42, 'Review @lawyer', {
      parentCommentId: 5, pageNumber: 3
    });
    expect(details.documentComments).toHaveLength(1);
    expect(details.replyingToCommentId).toBeNull();
  });
});
