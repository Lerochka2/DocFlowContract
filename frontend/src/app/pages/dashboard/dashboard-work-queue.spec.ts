import { describe, expect, it } from 'vitest';
import { ApprovalStep } from '../../core/approval/approval.service';
import { WorkspaceDocument } from '../../core/workspace/workspace.service';
import { buildWorkQueue } from './dashboard-work-queue';

const document = (documentId: number, status: string): WorkspaceDocument => ({
  documentId, fileId: documentId, originalName: `Документ ${documentId}.pdf`,
  documentType: 'CONTRACT', status, documentNumber: null, documentDate: null,
  subject: null, amount: null, currency: null, expirationStatus: null,
  daysUntilExpiration: null, createdAt: '2026-12-01T10:00:00', updatedAt: null
});

const step = (documentId: number, status: 'PENDING' | 'IN_PROGRESS', dueAt: string): ApprovalStep => ({
  stepId: documentId, documentId, documentNumber: null, documentType: 'CONTRACT',
  documentStatus: 'VERIFIED', documentVersionId: null, documentVersionNumber: null,
  stepOrder: 1, roleCode: 'LAWYER', status, routingReason: null,
  assignedUserId: status === 'IN_PROGRESS' ? 7 : null,
  assignedUserFullName: null, comment: null, dueAt,
  startedAt: null, completedAt: null, completedByUserId: null,
  completedByUserFullName: null, createdAt: null
});

describe('dashboard work queue', () => {
  it('shows only the specialist approval queue and puts overdue work first', () => {
    const items = buildWorkQueue(
      [document(1, 'VERIFIED'), document(2, 'VERIFIED'), document(3, 'SENT_TO_SED')],
      [step(1, 'PENDING', '2026-12-24T10:00:00'), step(2, 'IN_PROGRESS', '2026-12-19T10:00:00')],
      'LAWYER', new Date('2026-12-20T10:00:00')
    );

    expect(items.map(item => item.documentId)).toEqual([2, 1]);
    expect(items[0]).toMatchObject({ actionLabel: 'Продолжить проверку', urgency: 'overdue' });
    expect(items[1]).toMatchObject({ actionLabel: 'Взять в работу', urgency: 'normal' });
  });

  it('limits specialist steps to documents in the selected dashboard scope', () => {
    const items = buildWorkQueue(
      [document(1, 'VERIFIED')],
      [step(1, 'PENDING', '2026-12-24T10:00:00'), step(2, 'PENDING', '2026-12-24T10:00:00')],
      'LAWYER', new Date('2026-12-20T10:00:00')
    );

    expect(items.map(item => item.documentId)).toEqual([1]);
  });

  it('shows operator actions without completed or specialist-only documents', () => {
    const items = buildWorkQueue(
      [document(1, 'SENT_TO_SED'), document(2, 'VERIFIED'),
        document(3, 'READY_FOR_SED'), document(4, 'REVIEW_REQUIRED'),
        document(5, 'ARCHIVED'), document(6, 'UPLOADED')],
      [], 'DOCUMENT_OPERATOR', new Date('2026-12-20T10:00:00')
    );

    expect(items.map(item => item.documentId)).toEqual([4, 6, 3]);
    expect(items.map(item => item.actionLabel)).toEqual([
      'Проверить', 'Запустить AI-анализ', 'Отправить в СЭД'
    ]);
  });

  it('includes expiring contracts and does not create a duplicate for another action', () => {
    const expiring = { ...document(7, 'SENT_TO_SED'), expirationStatus: 'EXPIRING_SOON', daysUntilExpiration: 5 };
    const overdue = { ...document(8, 'READY_FOR_SED'), expirationStatus: 'EXPIRED', daysUntilExpiration: -2 };
    const items = buildWorkQueue([expiring, overdue], [], 'DOCUMENT_OPERATOR');

    expect(items.map(item => item.documentId)).toEqual([8, 7]);
    expect(items[0]).toMatchObject({ actionLabel: 'Отправить в СЭД', urgency: 'overdue', dueLabel: 'Срок истёк' });
    expect(items[1]).toMatchObject({ actionLabel: 'Проверить срок', urgency: 'soon', dueLabel: 'Срок истекает' });
  });

  it('does not put an unavailable SED error action in the queue', () => {
    expect(buildWorkQueue([document(9, 'SED_ERROR')], [], 'DOCUMENT_OPERATOR')).toEqual([]);
  });
});
