import { Injectable } from '@angular/core';
import type { DashboardReportInput } from './dashboard-report';

/** передаёт загруженные данные в генератор PDF-отчёта. */
@Injectable({ providedIn: 'root' })
export class DashboardReportExporter {
  async download(input: DashboardReportInput): Promise<void> {
    const { downloadDashboardReport } = await import('./dashboard-report');
    return downloadDashboardReport(input);
  }
}
