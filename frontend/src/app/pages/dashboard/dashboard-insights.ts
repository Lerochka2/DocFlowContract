import { WorkspaceActivity, WorkspaceDashboard } from '../../core/workspace/workspace.service';

export interface WeeklyActivityForecast {
  expected: number;
  low: number;
  high: number;
  backtestMae: number;
  backtestWeeks: number;
}

/** Проверяет четыре прошлых прогноза перед показом оценки следующей недели. */
export function forecastWeeklyActivity(activity: WorkspaceActivity | null): WeeklyActivityForecast | null {
  if (!activity || activity.activity.length < 56) return null;
  const days = activity.activity.slice(-56);
  const dates = days.map(day => Date.parse(`${day.date}T00:00:00Z`));
  if (dates.some((date, index) => !Number.isFinite(date)
    || new Date(date).toISOString().slice(0, 10) !== days[index].date
    || (index > 0 && date - dates[index - 1] !== 86400000))) return null;
  const counts = days.map(day => day.documentCount);
  if (counts.some(count => !Number.isInteger(count) || count < 0)) return null;
  const weekly = [0, 7, 14, 21, 28, 35, 42, 49].map(start =>
    counts.slice(start, start + 7).reduce((sum, count) => sum + count, 0)
  );
  const recent = weekly.slice(-4);
  const total = recent.reduce((sum, count) => sum + count, 0);
  if (total < 8 || recent.filter(count => count > 0).length < 3) return null;
  const errors = [4, 5, 6, 7].map(index => Math.abs(
    weekly.slice(index - 4, index).reduce((sum, count) => sum + count, 0) / 4 - weekly[index]
  ));
  const mae = errors.reduce((sum, error) => sum + error, 0) / errors.length;
  if (mae > Math.max(2, total / 4 * 0.5)) return null;
  return {
    expected: Math.round(total / 4),
    low: Math.min(...recent),
    high: Math.max(...recent),
    backtestMae: Math.round(mae * 10) / 10,
    backtestWeeks: 4
  };
}

function percent(count: number, total: number): number {
  return total > 0 ? Math.round(count / total * 100) : 0;
}

function contractNoun(count: number): string {
  return count % 10 === 1 && count % 100 !== 11 ? 'договора' : 'договоров';
}

/** Правила используют только наблюдаемые показатели текущей области документов. */
export function buildDashboardInsights(dashboard: WorkspaceDashboard): string[] {
  const insights: string[] = [];
  if (dashboard.approvalOverdue > 0) {
    insights.push(`Просрочены ${dashboard.approvalOverdue} этапов согласования — требуется решение.`);
  }
  if (dashboard.expiredContracts > 0) {
    insights.push(`У ${dashboard.expiredContracts} ${contractNoun(dashboard.expiredContracts)} срок действия уже истёк.`);
  }
  if (dashboard.reviewRequired > 0) {
    insights.push(`Ручной проверки ожидают ${dashboard.reviewRequired} из ${dashboard.totalDocuments} документов (${percent(dashboard.reviewRequired, dashboard.totalDocuments)}%).`);
  }
  if (dashboard.expiringSoonContracts > 0) {
    insights.push(`У ${dashboard.expiringSoonContracts} ${contractNoun(dashboard.expiringSoonContracts)} срок истечёт в ближайшие 30 дней.`);
  }
  if (dashboard.highRiskContracts > 0 && dashboard.riskAnalyzedDocuments > 0) {
    insights.push(`Высокий риск отмечен у ${dashboard.highRiskContracts} из ${dashboard.riskAnalyzedDocuments} документов с актуальным анализом.`);
  }
  return insights.length ? insights : ['По текущим показателям критичных сигналов не обнаружено.'];
}
