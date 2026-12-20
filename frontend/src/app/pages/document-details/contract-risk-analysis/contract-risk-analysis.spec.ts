import { describe, expect, it, vi } from 'vitest';
import { Subject } from 'rxjs';
import { AiRiskAnalysis } from '../../../core/workspace/workspace.service';
import { ContractRiskAnalysisComponent } from './contract-risk-analysis';

describe('Risk page version guard', () => {
  it('opens a page only when the analysis belongs to the displayed PDF', () => {
    const component = Object.create(ContractRiskAnalysisComponent.prototype) as ContractRiskAnalysisComponent;
    Object.assign(component, {
      currentFileId: 101,
      result: { sourceFileId: 100 },
      pageRequested: { emit: vi.fn() }
    });

    component.openRiskPage(2);
    expect(component.pageRequested.emit).not.toHaveBeenCalled();

    component.result!.sourceFileId = 101;
    component.openRiskPage(2);
    expect(component.pageRequested.emit).toHaveBeenCalledWith(2);
  });

  it('ignores an older response after a replacement PDF is loaded', () => {
    const oldResponse = new Subject<AiRiskAnalysis | null>();
    const newResponse = new Subject<AiRiskAnalysis | null>();
    const getLatestContractRiskAnalysis = vi.fn()
      .mockReturnValueOnce(oldResponse)
      .mockReturnValueOnce(newResponse);
    const component = Object.create(ContractRiskAnalysisComponent.prototype) as ContractRiskAnalysisComponent;
    Object.assign(component, {
      documentId: 42,
      currentFileId: 100,
      requestGeneration: 0,
      loadingPrevious: false,
      result: null,
      workspaceService: { getLatestContractRiskAnalysis },
      changeDetectorRef: { markForCheck: vi.fn() }
    });

    component.loadLatest();
    component.invalidateForNewVersion();
    component.currentFileId = 101;
    component.loadLatest();
    oldResponse.next({ sourceFileId: 100 } as AiRiskAnalysis);
    expect(component.result).toBeNull();
    newResponse.next({ sourceFileId: 101 } as AiRiskAnalysis);
    expect(component.result?.sourceFileId).toBe(101);
  });
});
