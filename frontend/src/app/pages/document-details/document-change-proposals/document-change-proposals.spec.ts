import '@angular/compiler';
import { describe, expect, it, vi } from 'vitest';
import { of } from 'rxjs';
import { DocumentChangeProposalsComponent } from './document-change-proposals';
import { DocumentVersion } from '../../../core/versioning/document-version.service';

const versions = [{ versionId: 11, versionNumber: 2, currentVersion: true }] as DocumentVersion[];

function component() {
  const create = vi.fn().mockReturnValue(of({ id: 1 }));
  const decide = vi.fn().mockReturnValue(of({ id: 1 }));
  const list = vi.fn().mockReturnValue(of([]));
  const instance = new DocumentChangeProposalsComponent(
    { create, decide, list } as any, { markForCheck: vi.fn() } as any);
  instance.documentId = 42;
  instance.versions = versions;
  instance.canPropose = true;
  instance.canDecide = true;
  return { instance, create, decide, list };
}

describe('согласование правок PDF', () => {
  it('привязывает новое предложение к текущей версии и странице', () => {
    const { instance, create } = component();
    const changed = vi.fn();
    instance.changed.subscribe(changed);
    instance.pageNumber = 3;
    instance.originalText = ' Оплата через 3 дня ';
    instance.proposedText = ' Оплата через 10 дней ';
    instance.reason = ' Нужен срок для проверки ';
    instance.submit();
    expect(create).toHaveBeenCalledWith(42, {
      versionId: 11, pageNumber: 3, originalText: 'Оплата через 3 дня',
      proposedText: 'Оплата через 10 дней', reason: 'Нужен срок для проверки'
    });
    expect(changed).toHaveBeenCalledOnce();
  });

  it('не создаёт правку при устаревшей версии или пустом фрагменте', () => {
    const { instance, create } = component();
    instance.versions = [{ ...versions[0], currentVersion: false }];
    instance.pageNumber = 1;
    instance.originalText = 'было';
    instance.proposedText = 'стало';
    instance.reason = 'причина';
    instance.submit();
    expect(create).not.toHaveBeenCalled();
    instance.versions = versions;
    instance.originalText = '  ';
    instance.submit();
    expect(create).not.toHaveBeenCalled();
  });

  it('требует причину отказа до отправки решения', () => {
    const { instance, decide } = component();
    instance.decisionComments[8] = '  ';
    instance.review(8, 'REJECTED');
    expect(decide).not.toHaveBeenCalled();
    instance.decisionComments[8] = 'Не подходит';
    instance.review(8, 'REJECTED');
    expect(decide).toHaveBeenCalledWith(42, 8, { decision: 'REJECTED', comment: 'Не подходит' });
  });

  it('перед экспортом получает свежий статус правок с сервера', async () => {
    const { instance, list } = component();
    instance.items = [{ id: 5, status: 'PENDING' }] as any;
    list.mockReturnValue(of([{ id: 5, status: 'ACCEPTED' }]));
    await instance.exportPdf();
    expect(list).toHaveBeenCalledWith(42);
    expect(instance.items).toEqual([{ id: 5, status: 'ACCEPTED' }]);
  });
});
