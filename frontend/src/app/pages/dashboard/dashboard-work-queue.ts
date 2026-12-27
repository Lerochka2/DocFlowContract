import { ApprovalStep } from '../../core/approval/approval.service';
import { WorkspaceDocument } from '../../core/workspace/workspace.service';

export interface DashboardWorkItem {
  documentId: number;
  name: string;
  number: string | null;
  actionLabel: string;
  reason: string;
  dueAt: string | null;
  dueLabel: string | null;
  urgency: 'overdue' | 'soon' | 'normal';
  priority: number;
}

const operatorActions: Record<string, { label: string; reason: string; priority: number }> = {
  REVIEW_REQUIRED: { label: 'Проверить', reason: 'Требуется ручная проверка AI', priority: 0 },
  PROCESSING_FAILED: { label: 'Повторить анализ', reason: 'Не завершена обработка PDF', priority: 1 },
  UPLOADED: { label: 'Запустить AI-анализ', reason: 'Документ ещё не обработан', priority: 2 },
  RETURNED_FOR_CORRECTION: { label: 'Исправить', reason: 'Документ возвращён на доработку', priority: 3 },
  LINK_REQUIRED: { label: 'Привязать', reason: 'Нужно связать с договором', priority: 4 },
  APPROVED: { label: 'Подготовить к СЭД', reason: 'Согласование завершено', priority: 6 },
  READY_FOR_SED: { label: 'Отправить в СЭД', reason: 'Документ готов к отправке', priority: 7 }
};

/** собирает только доступные пользователю действия, не смешивая очередь специалиста с действиями оператора. */
export function buildWorkQueue(
  documents: WorkspaceDocument[],
  approvalSteps: ApprovalStep[],
  role: string,
  now: Date = new Date()
): DashboardWorkItem[] {
  if (role === 'LAWYER' || role === 'CONTRACT_MANAGER') {
    const byId = new Map(documents.map(document => [document.documentId, document]));
    return approvalSteps
      .filter(step => byId.has(step.documentId) && (step.status === 'PENDING' || step.status === 'IN_PROGRESS'))
      .map(step => {
        const document = byId.get(step.documentId);
        return {
          documentId: step.documentId,
          name: document?.originalName || `Документ #${step.documentId}`,
          number: step.documentNumber ?? document?.documentNumber ?? null,
          actionLabel: step.status === 'IN_PROGRESS' ? 'Продолжить проверку' : 'Взять в работу',
          reason: step.status === 'IN_PROGRESS' ? 'Назначено вам' : 'Ожидает специалиста',
          dueAt: step.dueAt,
          dueLabel: null,
          urgency: getUrgency(step.dueAt, now),
          priority: step.status === 'IN_PROGRESS' ? 0 : 1
        } satisfies DashboardWorkItem;
      })
      .sort(compareWorkItems);
  }

  if (role !== 'ADMIN' && role !== 'DOCUMENT_OPERATOR') return [];

  return documents
    .flatMap(document => {
      const action = operatorActions[document.status ?? ''];
      const expiration = document.documentType === 'CONTRACT' && document.status !== 'ARCHIVED'
        ? document.expirationStatus : null;
      const dueLabel = expiration === 'EXPIRED' ? 'Срок истёк'
        : expiration === 'EXPIRING_SOON' ? 'Срок истекает' : null;
      if (!action && !dueLabel) return [];
      return [{
        documentId: document.documentId,
        name: document.originalName || `Документ #${document.documentId}`,
        number: document.documentNumber,
        actionLabel: action?.label ?? 'Проверить срок',
        reason: action?.reason ?? 'Проверьте срок действия договора',
        dueAt: null,
        dueLabel,
        urgency: expiration === 'EXPIRED' ? 'overdue' as const
          : expiration === 'EXPIRING_SOON' ? 'soon' as const : 'normal' as const,
        priority: action?.priority ?? 8
      }];
    })
    .sort(compareWorkItems);
}

function getUrgency(dueAt: string | null, now: Date): DashboardWorkItem['urgency'] {
  if (!dueAt) return 'normal';
  const due = new Date(dueAt).getTime();
  if (!Number.isFinite(due)) return 'normal';
  if (due < now.getTime()) return 'overdue';
  return due - now.getTime() <= 48 * 60 * 60 * 1000 ? 'soon' : 'normal';
}

function compareWorkItems(a: DashboardWorkItem, b: DashboardWorkItem): number {
  const urgencyRank = { overdue: 0, soon: 1, normal: 2 };
  return urgencyRank[a.urgency] - urgencyRank[b.urgency]
    || a.priority - b.priority
    || (a.dueAt ?? '').localeCompare(b.dueAt ?? '')
    || a.documentId - b.documentId;
}
