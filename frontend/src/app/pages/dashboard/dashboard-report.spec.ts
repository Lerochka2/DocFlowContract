import { describe, expect, it } from 'vitest';
import { WorkspaceDashboard, WorkspaceDocument } from '../../core/workspace/workspace.service';
import { buildDashboardReportData, createDashboardReport, PdfConstructor } from './dashboard-report';

const dashboard = {
  totalDocuments: 7,
  reviewRequired: 2,
  linkRequired: 1,
  readyForSed: 1,
  sentToSed: 1,
  expiringSoonContracts: 2,
  expiredContracts: 1,
  approvalCycles: 3,
  approvalSlaCompliancePercent: 75,
  riskAnalyzedDocuments: 4
} as WorkspaceDashboard;

const documents = [
  { documentId: 1, documentType: 'CONTRACT', status: 'REVIEW_REQUIRED' },
  { documentId: 2, documentType: 'AMENDMENT_CHANGE', status: 'READY_FOR_SED' },
  { documentId: 3, documentType: null, status: 'SENT_TO_SED' }
] as WorkspaceDocument[];

describe('dashboard PDF data', () => {
  it('separates the current snapshot from the selected activity period and respects specialist scope', () => {
    const report = buildDashboardReportData({
      dashboard, documents, role: 'LAWYER', userName: 'Анна Петрова',
      activityDays: 30, createdAt: new Date('2026-12-14T10:00:00'),
      activity: {
        days: 30, today: 1, last7Days: 2, last30Days: 3,
        averagePerDay30: 0.1, maxDailyDocuments: 2,
        activity: [{ date: '2026-12-13', documentCount: 2 }, { date: '2026-12-14', documentCount: 1 }],
        timeActivity: []
      }
    });

    expect(report.scopeLabel).toContain('роли');
    expect(report.snapshotTotal).toBe(7);
    expect(report.activityPeriodLabel).toContain('30 дней');
    expect(report.activityTotal).toBe(3);
    expect(report.actionableCount).toBe(1);
    expect(report.classCounts.find(item => item.code === 'CONTRACT')?.count).toBe(1);
  });

  it('shows missing activity explicitly and keeps zero percentages finite', () => {
    const report = buildDashboardReportData({
      dashboard: { ...dashboard, totalDocuments: 0 }, documents: [],
      role: 'ADMIN', userName: 'Администратор', activityDays: 90,
      createdAt: new Date('2026-12-14T10:00:00'), activity: null
    });

    expect(report.scopeLabel).toContain('системе');
    expect(report.activityTotal).toBeNull();
    expect(report.classCounts.every(item => item.percent === 0)).toBe(true);
    expect(report.statusRows.every(item => Number.isFinite(item.percent))).toBe(true);
  });

  it('does not attach stale activity from a previously selected period', () => {
    const report = buildDashboardReportData({
      dashboard, documents, role: 'ADMIN', userName: 'Администратор',
      activityDays: 90, createdAt: new Date('2026-12-14T10:00:00'),
      activity: {
        days: 30, today: 1, last7Days: 2, last30Days: 3,
        averagePerDay30: 0.1, maxDailyDocuments: 2,
        activity: [{ date: '2026-12-14', documentCount: 3 }], timeActivity: []
      }
    });

    expect(report.activityTotal).toBeNull();
    expect(report.activityBars).toEqual([]);
  });

});

describe('dashboard PDF sections', () => {
  it('renders only selected sections and numbers the resulting pages', () => {
    const labels: string[] = [];
    let extraPages = 0;
    class FakePdf {
      addPage() { extraPages++; }
      addFileToVFS() {}
      addFont() {}
      setFont() {}
      setFontSize() {}
      setTextColor() {}
      setFillColor() {}
      setDrawColor() {}
      setLineWidth() {}
      roundedRect() {}
      rect() {}
      line() {}
      text(value: string | string[]) { labels.push(Array.isArray(value) ? value.join(' ') : value); }
      splitTextToSize(value: string) { return [value]; }
      getTextWidth(value: string) { return value.length; }
      output() { return new Blob(['pdf']); }
    }
    createDashboardReport({
      dashboard, documents, role: 'ADMIN', userName: 'Администратор',
      activityDays: 90, createdAt: new Date('2026-12-14T10:00:00'), activity: null,
      sections: ['overview', 'worklist']
    }, FakePdf as unknown as PdfConstructor, { regular: '', bold: '' });

    expect(extraPages).toBe(1);
    expect(labels).toContain('Сводка по документам');
    expect(labels).toContain('Документы в работе');
    expect(labels).not.toContain('Типы и этапы');
    expect(labels).toContain('2 / 2');
    expect(labels).toContain('АВТОМАТИЧЕСКИЕ ВЫВОДЫ');
  });

  it('keeps long report metadata inside the page and labels each section', () => {
    const drawn: Array<{ value: string; x: number; y: number }> = [];
    class BoundsPdf {
      addPage() {}
      addFileToVFS() {}
      addFont() {}
      setFont() {}
      setFontSize() {}
      setTextColor() {}
      setFillColor() {}
      setDrawColor() {}
      setLineWidth() {}
      roundedRect() {}
      rect() {}
      line() {}
      text(value: string | string[], x: number, y: number) {
        for (const line of Array.isArray(value) ? value : [value]) drawn.push({ value: line, x, y });
      }
      splitTextToSize(value: string) { return [value]; }
      getTextWidth(value: string) { return value.length; }
      output() { return new Blob(['pdf']); }
    }
    createDashboardReport({
      dashboard, documents, role: 'ADMIN', userName: 'Очень длинное имя специалиста '.repeat(12),
      activityDays: 30, createdAt: new Date('2026-12-14T10:00:00'), activity: null,
      sections: ['overview', 'structure']
    }, BoundsPdf as unknown as PdfConstructor, { regular: '', bold: '' });

    expect(drawn.some(item => item.value === '01 / СВОДКА')).toBe(true);
    expect(drawn.some(item => item.value === '02 / СТРУКТУРА')).toBe(true);
    expect(drawn.filter(item => item.value.startsWith('Подготовлен:')).every(item => item.value.length <= 174)).toBe(true);
    expect(drawn.every(item => item.y >= 0 && item.y <= 297)).toBe(true);
  });
});
