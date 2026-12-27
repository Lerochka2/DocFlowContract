import { lastValueFrom, of, throwError, toArray } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { processDocumentBatch } from './document-batch-upload';

function pdf(name: string): File {
  return new File(['%PDF-1.7'], name, { type: 'application/pdf' });
}

describe('PDF batch upload', () => {
  it('continues after a failed upload and does not analyze duplicates', async () => {
    const uploadDocument = vi.fn((file: File) => {
      if (file.name === 'bad.pdf') return throwError(() => new Error('offline'));
      if (file.name === 'same.pdf') return of({ documentId: 9, duplicateDetected: true });
      return of({ documentId: 10, duplicateDetected: false });
    });
    const analyzeDocument = vi.fn(() => of({ reviewRequired: true }));

    const results = await lastValueFrom(processDocumentBatch(
      [pdf('bad.pdf'), pdf('same.pdf'), pdf('new.pdf')],
      { uploadDocument, analyzeDocument }
    ).pipe(toArray()));

    expect(results.map(result => result.status)).toEqual(['upload_failed', 'duplicate', 'review']);
    expect(results.map(result => result.name)).toEqual(['bad.pdf', 'same.pdf', 'new.pdf']);
    expect(analyzeDocument).toHaveBeenCalledTimes(1);
    expect(analyzeDocument).toHaveBeenCalledWith(10);
  });

  it('rejects a non-PDF locally but processes the next file', async () => {
    const uploadDocument = vi.fn(() => of({ documentId: 5, duplicateDetected: false }));
    const analyzeDocument = vi.fn(() => of({ reviewRequired: false }));

    const results = await lastValueFrom(processDocumentBatch(
      [new File(['text'], 'note.txt'), pdf('contract.pdf')],
      { uploadDocument, analyzeDocument }
    ).pipe(toArray()));

    expect(results.map(result => result.status)).toEqual(['invalid', 'ready']);
    expect(uploadDocument).toHaveBeenCalledTimes(1);
  });
});
