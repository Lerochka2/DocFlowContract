import { WorkspaceActivity, WorkspaceDashboard } from '../../core/workspace/workspace.service';

export interface WeeklyActivityForecast {
  expected: number;
  low: number;
  high: number;
}

/** Прозрачная оценка по четырём завершённым семидневным окнам наблюдения. */
export function forecastWeeklyActivity(activity: WorkspaceActivity | null): WeeklyActivityForecast | null {
  if (!activity || activity.activity.length < 28) return null;
  const counts = activity.activity.slice(-28).map(day => day.documentCount);
  if (counts.some(count => !Number.isFinite(count) || count < 0)) return null;
  const weekly = [0, 7, 14, 21].map(start =>
    counts.slice(start, start + 7).reduce((sum, count) => sum + count, 0)
  );
  const total = weekly.reduce((sum, count) => sum + count, 0);
  if (total < 8 || weekly.filter(count => count > 0).length < 3) return null;
  return {
    expected: Math.round(total / 4),
    low: Math.min(...weekly),
    high: Math.max(...weekly)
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
