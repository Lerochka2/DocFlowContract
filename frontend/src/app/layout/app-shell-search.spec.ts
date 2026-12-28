import { describe, expect, it, vi } from 'vitest';
import { AppShell } from './app-shell';
import type { WorkspaceDocument } from '../core/workspace/workspace.service';

describe('PDF content search navigation', () => {
  it('opens the matching page when the result came from PDF text', () => {
    const navigate = vi.fn();
    const shell = Object.create(AppShell.prototype) as AppShell;
    Object.assign(shell, { searchOpen: true, router: { navigate } });
    shell.openSearchResult({ documentId: 42, matchPageNumber: 3 } as unknown as WorkspaceDocument);
    expect(navigate).toHaveBeenCalledWith(['/documents', 42], { queryParams: { page: 3 } });
    expect(shell.searchOpen).toBe(false);
  });

  it('opens metadata matches without a page parameter', () => {
    const navigate = vi.fn();
    const shell = Object.create(AppShell.prototype) as AppShell;
    Object.assign(shell, { searchOpen: true, router: { navigate } });
    shell.openSearchResult({ documentId: 43, matchPageNumber: null } as unknown as WorkspaceDocument);
    expect(navigate).toHaveBeenCalledWith(['/documents', 43]);
  });
});
