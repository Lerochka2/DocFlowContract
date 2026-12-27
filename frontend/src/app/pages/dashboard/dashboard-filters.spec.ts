import { describe, expect, it } from 'vitest';
import { WorkspaceDocument } from '../../core/workspace/workspace.service';
import { countFilterOptions, filterDashboardDocuments } from './dashboard-filters';

const documents = [
  { documentId: 1, documentType: 'CONTRACT', status: 'REVIEW_REQUIRED', expirationStatus: 'EXPIRING_SOON' },
  { documentId: 2, documentType: 'CONTRACT', status: 'VERIFIED', expirationStatus: 'ACTIVE' },
  { documentId: 3, documentType: 'APPENDIX', status: 'VERIFIED', expirationStatus: 'ACTIVE' }
] as WorkspaceDocument[];

describe('dashboard linked filters', () => {
  it('applies type, status and expiration together', () => {
    expect(filterDashboardDocuments(documents, {
      type: 'CONTRACT', status: 'VERIFIED', expirationStatus: 'ACTIVE'
    }).map(document => document.documentId)).toEqual([2]);
  });

  it('counts each filter option against the other active filters', () => {
    const options = countFilterOptions(documents, {
      type: 'CONTRACT', status: '', expirationStatus: 'ACTIVE'
    });
    expect(options.type['CONTRACT']).toBe(1);
    expect(options.type['APPENDIX']).toBe(1);
    expect(options.status['VERIFIED']).toBe(1);
    expect(options.status['REVIEW_REQUIRED']).toBe(0);
    expect(options.expirationStatus['ACTIVE']).toBe(1);
    expect(options.expirationStatus['EXPIRING_SOON']).toBe(1);
  });
});
