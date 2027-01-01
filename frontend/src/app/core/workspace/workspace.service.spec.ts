import { firstValueFrom, of } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { WorkspaceService } from './workspace.service';

describe('Workspace document paging', () => {
  it('sends filters and page bounds to the workspace endpoint', async () => {
    const get = vi.fn(() => of({ items: [], total: 0, page: 2, size: 25 }));
    const service = new WorkspaceService({ get } as any);

    await firstValueFrom(service.getDocumentPage('  поставка  ', 'CONTRACT', '', 'ACTIVE', 2, 25));

    const [url, options] = get.mock.calls[0] as any;
    expect(url).toBe('http://localhost:8080/api/workspace/documents');
    expect(options.params.get('query')).toBe('поставка');
    expect(options.params.get('expirationStatus')).toBe('ACTIVE');
    expect(options.params.get('page')).toBe('2');
    expect(options.params.get('size')).toBe('25');
  });

  it('collects every bounded page for existing whole-list consumers', async () => {
    const service = Object.create(WorkspaceService.prototype) as WorkspaceService;
    const firstPage = Array.from({ length: 100 }, (_, index) => ({ documentId: index + 1 }));
    const getDocumentPage = vi.fn((...args: any[]) => of(args[4] === 0
      ? { items: firstPage, total: 101, page: 0, size: 100 }
      : { items: [{ documentId: 101 }], total: 101, page: 1, size: 100 }));
    Object.assign(service, { getDocumentPage });

    const documents = await firstValueFrom(service.getDocuments());

    expect(documents).toHaveLength(101);
    expect(documents.at(-1)?.documentId).toBe(101);
    expect(getDocumentPage).toHaveBeenCalledTimes(2);
  });
});
