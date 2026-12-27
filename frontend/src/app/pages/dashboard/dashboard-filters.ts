import { WorkspaceDocument } from '../../core/workspace/workspace.service';

export interface DashboardFilters {
  type: string;
  status: string;
  expirationStatus: string;
}

export type DashboardFilterKey = keyof DashboardFilters;

export function filterDashboardDocuments(documents: WorkspaceDocument[], filters: DashboardFilters): WorkspaceDocument[] {
  return documents.filter(document =>
    (!filters.type || document.documentType === filters.type) &&
    (!filters.status || document.status === filters.status) &&
    (!filters.expirationStatus || document.expirationStatus === filters.expirationStatus)
  );
}

/** Для каждого поля считает варианты после применения двух остальных полей. */
export function countFilterOptions(documents: WorkspaceDocument[], filters: DashboardFilters): Record<DashboardFilterKey, Record<string, number | undefined>> {
  const result: Record<DashboardFilterKey, Record<string, number | undefined>> = {
    type: {}, status: {}, expirationStatus: {}
  };
  for (const key of Object.keys(result) as DashboardFilterKey[]) {
    for (const document of documents) {
      const code = key === 'type' ? document.documentType : document[key];
      if (code) result[key][code] = 0;
    }
    const scope = filterDashboardDocuments(documents, { ...filters, [key]: '' });
    for (const document of scope) {
      const code = key === 'type' ? document.documentType : document[key];
      if (code) result[key][code] = (result[key][code] ?? 0) + 1;
    }
  }
  return result;
}
