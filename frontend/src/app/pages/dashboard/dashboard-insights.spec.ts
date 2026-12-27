import { describe, expect, it } from 'vitest';
import { WorkspaceActivity, WorkspaceDashboard } from '../../core/workspace/workspace.service';
import { buildDashboardInsights, forecastWeeklyActivity } from './dashboard-insights';

describe('dashboard automatic analysis', () => {
  it('uses four observed weeks to estimate next-week activity with an empirical range', () => {
    const activity = {
      days: 30,
      activity: Array.from({ length: 30 }, (_, index) => ({
        date: `2026-12-${String(index + 1).padStart(2, '0')}`,
        documentCount: [1, 2, 3, 4][Math.floor(Math.max(0, index - 2) / 7)] ?? 4
      }))
    } as WorkspaceActivity;

    expect(forecastWeeklyActivity(activity)).toEqual({ expected: 18, low: 7, high: 28 });
  });

  it('does not extrapolate from sparse or missing activity', () => {
    expect(forecastWeeklyActivity(null)).toBeNull();
    expect(forecastWeeklyActivity({
      days: 30,
      activity: Array.from({ length: 30 }, (_, index) => ({ date: `2026-12-${index + 1}`, documentCount: 0 }))
    } as WorkspaceActivity)).toBeNull();
  });

  it('makes conclusions from the selected scope rather than fixed text', () => {
    const dashboard = {
      totalDocuments: 10, reviewRequired: 2, expiringSoonContracts: 1,
      expiredContracts: 0, approvalOverdue: 0, highRiskContracts: 1,
      riskAnalyzedDocuments: 4
    } as WorkspaceDashboard;

    expect(buildDashboardInsights(dashboard)).toEqual([
      'Ручной проверки ожидают 2 из 10 документов (20%).',
      'У 1 договора срок истечёт в ближайшие 30 дней.',
      'Высокий риск отмечен у 1 из 4 документов с актуальным анализом.'
    ]);
  });

  it('uses correct wording for several expiring contracts', () => {
    expect(buildDashboardInsights({
      totalDocuments: 3, reviewRequired: 0, expiringSoonContracts: 2,
      expiredContracts: 0, approvalOverdue: 0, highRiskContracts: 0,
      riskAnalyzedDocuments: 0
    } as WorkspaceDashboard)).toContain('У 2 договоров срок истечёт в ближайшие 30 дней.');
  });
});
