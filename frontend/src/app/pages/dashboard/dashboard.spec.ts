import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { Dashboard } from './dashboard';

describe('Dashboard access', () => {
  it('ends the session and opens login when dashboard data returns 401', () => {
    const logout = vi.fn();
    const navigate = vi.fn();
    const dashboard = Object.create(Dashboard.prototype) as Dashboard;
    Object.assign(dashboard, {
      workspaceService: {
        getDashboard: () => throwError(() => new HttpErrorResponse({ status: 401 })),
        getDocuments: () => of([])
      },
      authService: { logout },
      router: { navigate },
      changeDetectorRef: { markForCheck: vi.fn() },
      loading: false,
      errorMessage: ''
    });

    dashboard.loadDashboard();

    expect(logout).toHaveBeenCalledOnce();
    expect(navigate).toHaveBeenCalledWith(['/login']);
    expect(dashboard.loading).toBe(false);
  });
});
