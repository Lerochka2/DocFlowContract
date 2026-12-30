import { describe, expect, it } from 'vitest';
import { createChangeProposalsReport } from './change-proposals-report';
import { DocumentChangeProposal } from '../../../core/versioning/document-change-proposal.service';

class FakePdf {
  static last: FakePdf;
  lines: string[] = [];
  pages = 1;
  constructor() { FakePdf.last = this; }
  addPage() { this.pages += 1; }
  addFileToVFS() { }
  addFont() { }
  setFont() { }
  setFontSize() { }
  setTextColor() { }
  setFillColor() { }
  setDrawColor() { }
  roundedRect() { }
  line() { }
  text(value: string | string[]) { this.lines.push(...(Array.isArray(value) ? value : [value])); }
  splitTextToSize(value: string) { return value.match(/.{1,38}/gu) ?? ['']; }
  output() { return new Blob(['pdf']); }
}

describe('PDF-реестр правок', () => {
  it('содержит обе формулировки, решение и переносит длинный реестр на новые страницы', () => {
    const proposal = {
      id: 5, versionNumber: 2, pageNumber: 3, originalText: 'Оплата через 3 дня',
      proposedText: 'Оплата через 10 дней', reason: 'Уточнить сроки',
      status: 'ACCEPTED', authorFullName: 'Анна', reviewerFullName: 'Ирина',
      reviewComment: 'Согласовано', createdAt: '2026-12-29T12:00:00', reviewedAt: '2026-12-29T13:00:00'
    } as DocumentChangeProposal;
    const blob = createChangeProposalsReport(42, Array.from({ length: 12 }, () => proposal),
      FakePdf as any, { regular: 'font', bold: 'font' });
    expect(blob).toBeInstanceOf(Blob);
    expect(FakePdf.last.lines.join(' ')).toContain('Оплата через 3 дня');
    expect(FakePdf.last.lines.join(' ')).toContain('Оплата через 10 дней');
    expect(FakePdf.last.lines.join(' ')).toContain('Принята');
    expect(FakePdf.last.lines.join(' ')).toContain('Правка № 5');
    expect(FakePdf.last.lines.join(' ')).toContain('Ирина');
    expect(FakePdf.last.lines.join(' ')).toContain('29.12.2026');
    expect(FakePdf.last.pages).toBeGreaterThan(1);
  });
});
