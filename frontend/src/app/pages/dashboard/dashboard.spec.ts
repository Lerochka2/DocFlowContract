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

describe('Dashboard PDF export', () => {
  it('downloads a report from the loaded, role-scoped dashboard data', async () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    const dashboard = { totalDocuments: 3 } as Dashboard['dashboard'];
    const documents = [{ documentId: 1 }] as Dashboard['documents'];
    const activity = {
      days: 90, today: 0, last7Days: 0, last30Days: 0,
      averagePerDay30: 0, maxDailyDocuments: 0, activity: [], timeActivity: []
    } as NonNullable<Dashboard['activity']>;
    const download = vi.fn().mockResolvedValue(undefined);
    Object.assign(page, {
      dashboard, documents, activity, selectedActivityDays: 90,
      loading: false, activityLoading: false, reportGenerating: false,
      authService: { getCurrentUser: () => ({ role: 'LAWYER', fullName: 'Анна Петрова' }) },
      reportExporter: { download },
      changeDetectorRef: { markForCheck: vi.fn() }
    });

    await page.exportReport();

    expect(download).toHaveBeenCalledWith(expect.objectContaining({
      dashboard, documents, activity, activityDays: 90,
      role: 'LAWYER', userName: 'Анна Петрова'
    }));
    expect(page.reportGenerating).toBe(false);
  });

  it('keeps the dashboard usable and shows an error if PDF generation fails', async () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    Object.assign(page, {
      dashboard: { totalDocuments: 0 }, documents: [], activity: null,
      selectedActivityDays: 90, loading: false, activityLoading: false,
      reportGenerating: false, reportErrorMessage: '',
      authService: { getCurrentUser: () => null },
      reportExporter: { download: vi.fn().mockRejectedValue(new Error('PDF failed')) },
      changeDetectorRef: { markForCheck: vi.fn() }
    });

    await page.exportReport();

    expect(page.reportErrorMessage).toContain('Не удалось');
    expect(page.reportGenerating).toBe(false);
  });
});
