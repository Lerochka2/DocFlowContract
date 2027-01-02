import { describe, expect, it } from 'vitest';
import { WorkspaceActivity, WorkspaceDashboard } from '../../core/workspace/workspace.service';
import { buildDashboardInsights, forecastWeeklyActivity } from './dashboard-insights';

describe('dashboard automatic analysis', () => {
  const weeks = (values: number[]): WorkspaceActivity => ({
    days: 90,
    activity: values.flatMap((value, week) => Array.from({ length: 7 }, (_, day) => ({
      date: new Date(Date.UTC(2026, 9, 1 + week * 7 + day)).toISOString().slice(0, 10),
      documentCount: value
    })))
  } as WorkspaceActivity);

  it('backtests four historical weeks before displaying a stable forecast', () => {
    expect(forecastWeeklyActivity(weeks([2, 2, 2, 2, 2, 2, 2, 2]))).toEqual({
      expected: 14, low: 14, high: 14, backtestMae: 0, backtestWeeks: 4
    });
  });

  it('hides the forecast when retrospective errors are too large', () => {
    expect(forecastWeeklyActivity(weeks([1, 5, 1, 5, 1, 5, 1, 5]))).toBeNull();
  });

  it('does not treat four observed weeks as a validated forecast', () => {
    const activity = {
      days: 30,
      activity: weeks([1, 2, 3, 4]).activity
    } as WorkspaceActivity;
    expect(forecastWeeklyActivity(activity)).toBeNull();
  });

  it('hides the forecast if the day series has a gap', () => {
    const activity = weeks([2, 2, 2, 2, 2, 2, 2, 2]);
    activity.activity[20].date = '2026-12-31';
    expect(forecastWeeklyActivity(activity)).toBeNull();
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
