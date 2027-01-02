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

describe('Dashboard work queue', () => {
  it('loads the specialist approval queue after the dashboard documents', () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    const getMyQueue = vi.fn().mockReturnValue(of([{ stepId: 8, documentId: 42, status: 'PENDING' }]));
    Object.assign(page, {
      workspaceService: {
        getDashboard: () => of({ totalDocuments: 1 }),
        getDocuments: () => of([
          { documentId: 42, originalName: 'Договор.pdf', status: 'VERIFIED' },
          { documentId: 99, originalName: 'Другой договор.pdf', status: 'VERIFIED' }
        ])
      },
      approvalService: { getMyQueue },
      authService: { getCurrentUser: () => ({ role: 'LAWYER' }) },
      changeDetectorRef: { markForCheck: vi.fn() },
      queueLoading: false, queueErrorMessage: '', approvalSteps: []
    });

    page.loadDashboard();

    expect(getMyQueue).toHaveBeenCalledOnce();
    expect(page.workItems[0]).toMatchObject({ documentId: 42, actionLabel: 'Взять в работу' });
    expect(page.specialistActionableCount).toBe(1);
  });

  it('opens a selected work item in document details', () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    const navigate = vi.fn();
    Object.assign(page, { router: { navigate } });

    page.openWorkItem(42);

    expect(navigate).toHaveBeenCalledWith(['/documents', 42]);
  });

  it('can expand the full queue on the dashboard', () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    Object.assign(page, {
      documents: Array.from({ length: 6 }, (_, index) => ({
        documentId: index + 1, originalName: `${index + 1}.pdf`, status: 'UPLOADED'
      })),
      approvalSteps: [],
      showAllWorkItems: false,
      authService: { getCurrentUser: () => ({ role: 'DOCUMENT_OPERATOR' }) }
    });

    expect(page.visibleWorkItems).toHaveLength(5);
    page.toggleAllWorkItems();
    expect(page.visibleWorkItems).toHaveLength(6);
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
      reportSections: ['overview', 'structure', 'approvals', 'worklist'],
      typeOptions: [], expirationOptions: [],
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
      reportSections: ['overview', 'structure', 'approvals', 'worklist'],
      typeOptions: [], expirationOptions: [],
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

describe('Dashboard linked filters', () => {
  it('reloads summary and activity for the same scope and limits the visible documents', () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    const getDashboard = vi.fn().mockReturnValue(of({ totalDocuments: 1 }));
    const getActivity = vi.fn().mockReturnValue(of({ days: 90, activity: [], timeActivity: [] }));
    Object.assign(page, {
      workspaceService: {
        getDashboard,
        getActivity,
        getDocuments: () => of([
          { documentId: 1, documentType: 'CONTRACT', status: 'VERIFIED', expirationStatus: 'ACTIVE' },
          { documentId: 2, documentType: 'APPENDIX', status: 'VERIFIED', expirationStatus: 'ACTIVE' }
        ])
      },
      authService: { getCurrentUser: () => ({ role: 'ADMIN' }) },
      changeDetectorRef: { markForCheck: vi.fn() },
      filters: { type: '', status: '', expirationStatus: '' },
      selectedActivityDays: 90,
      approvalSteps: []
    });

    page.setFilter('type', 'CONTRACT');

    expect(getDashboard).toHaveBeenCalledWith('CONTRACT', '', '');
    expect(getActivity).toHaveBeenCalledWith(90, 'CONTRACT', '', '');
    expect(page.documents.map(document => document.documentId)).toEqual([1]);
    expect(page.dashboard.totalDocuments).toBe(1);
  });
});

describe('Dashboard report builder', () => {
  it('loads report templates saved for this account on the server', () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    Object.assign(page, {
      authService: { getCurrentUser: () => ({ userId: 78 }) },
      reportSectionOptions: [
        { code: 'overview' }, { code: 'structure' }, { code: 'approvals' }, { code: 'worklist' }
      ],
      savedReportTemplates: [],
      workspaceService: {
        getReportTemplates: () => of([{ name: 'Для юриста', sections: ['overview', 'approvals'] }]),
        saveReportTemplate: vi.fn().mockReturnValue(of({}))
      },
      changeDetectorRef: { markForCheck: vi.fn() }
    });

    page.loadSavedReportTemplates();
    page.chooseReportTemplate('saved:Для юриста');

    expect(page.reportSections).toEqual(['overview', 'approvals']);
    localStorage.removeItem('docflow.report-templates.78');
  });

  it('sends a saved report template to the server', () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    const saveReportTemplate = vi.fn().mockReturnValue(of({}));
    Object.assign(page, {
      authService: { getCurrentUser: () => ({ userId: 79 }) },
      reportSectionOptions: [{ code: 'overview' }, { code: 'approvals' }],
      reportSections: ['overview', 'approvals'],
      filters: { type: 'CONTRACT', status: '', expirationStatus: 'EXPIRING_SOON' },
      selectedActivityDays: 365,
      reportTemplateName: 'Мой отчёт', savedReportTemplates: [],
      workspaceService: { saveReportTemplate }
    });

    page.saveReportTemplate();

    expect(saveReportTemplate).toHaveBeenCalledWith({
      name: 'Мой отчёт', sections: ['overview', 'approvals'],
      filters: { type: 'CONTRACT', status: '', expirationStatus: 'EXPIRING_SOON' },
      activityDays: 365
    });
    localStorage.removeItem('docflow.report-templates.79');
  });

  it('restores saved filters and period when selecting a report template', () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    const loadDashboard = vi.fn();
    const loadActivity = vi.fn();
    Object.assign(page, {
      filters: { type: '', status: '', expirationStatus: '' }, selectedActivityDays: 90,
      savedReportTemplates: [{ name: 'Сроки', sections: ['overview'],
        filters: { type: 'CONTRACT', status: '', expirationStatus: 'EXPIRING_SOON' }, activityDays: 365 }],
      loadDashboard, loadActivity
    });
    page.chooseReportTemplate('saved:Сроки');
    expect(page.filters).toEqual({ type: 'CONTRACT', status: '', expirationStatus: 'EXPIRING_SOON' });
    expect(page.selectedActivityDays).toBe(365);
    expect(loadDashboard).toHaveBeenCalledOnce();
    expect(loadActivity).toHaveBeenCalledOnce();
  });

  it('uses a preset and then exports the selected custom sections', async () => {
    const page = Object.create(Dashboard.prototype) as Dashboard;
    const download = vi.fn().mockResolvedValue(undefined);
    Object.assign(page, {
      dashboard: { totalDocuments: 0 }, documents: [], activity: null,
      filters: { type: 'CONTRACT', status: '', expirationStatus: '' },
      selectedActivityDays: 90, loading: false, activityLoading: false,
      reportSectionOptions: [
        { code: 'overview' }, { code: 'structure' }, { code: 'approvals' }, { code: 'worklist' }
      ],
      typeOptions: [{ code: 'CONTRACT', label: 'Договор' }], expirationOptions: [],
      reportGenerating: false, reportErrorMessage: '',
      authService: { getCurrentUser: () => ({ role: 'ADMIN', fullName: 'Администратор' }) },
      reportExporter: { download }, changeDetectorRef: { markForCheck: vi.fn() }
    });

    page.chooseReportTemplate('operations');
    expect(page.reportSections).toEqual(['overview', 'structure', 'worklist']);
    page.toggleReportSection('structure', false);
    await page.exportReport();

    expect(download).toHaveBeenCalledWith(expect.objectContaining({
      sections: ['overview', 'worklist'], filterLabel: expect.stringContaining('Договор')
    }));
  });

  it('saves and reloads a named template for the current user', () => {
    const storageKey = 'docflow.report-templates.77';
    localStorage.removeItem(storageKey);
    const options = [
      { code: 'overview' }, { code: 'structure' }, { code: 'approvals' }, { code: 'worklist' }
    ];
    const page = Object.create(Dashboard.prototype) as Dashboard;
    Object.assign(page, {
      authService: { getCurrentUser: () => ({ userId: 77 }) },
      reportSectionOptions: options, reportSections: ['overview', 'approvals'],
      reportTemplateName: 'Сводка юриста', savedReportTemplates: []
    });

    page.saveReportTemplate();
    const reopened = Object.create(Dashboard.prototype) as Dashboard;
    Object.assign(reopened, {
      authService: { getCurrentUser: () => ({ userId: 77 }) },
      reportSectionOptions: options, savedReportTemplates: [],
      loadDashboard: vi.fn(), loadActivity: vi.fn()
    });
    reopened.loadSavedReportTemplates();
    reopened.chooseReportTemplate('saved:Сводка юриста');

    expect(reopened.reportSections).toEqual(['overview', 'approvals']);
    localStorage.removeItem(storageKey);
  });
});
