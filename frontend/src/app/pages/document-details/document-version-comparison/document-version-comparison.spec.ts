import { describe, expect, it, vi } from 'vitest';
import { of } from 'rxjs';
import { DocumentVersion } from '../../../core/versioning/document-version.service';
import { DocumentVersionComparisonComponent } from './document-version-comparison';

const versions = [
  { versionId: 12, versionNumber: 2 },
  { versionId: 11, versionNumber: 1 }
] as DocumentVersion[];

describe('сравнение версий документа', () => {
  it('выбирает две последние версии и запрашивает их в правильном порядке', () => {
    const compareVersions = vi.fn().mockReturnValue(of({ changes: [], metadataChanges: [] }));
    const component = new DocumentVersionComparisonComponent(
      { compareVersions } as any, { markForCheck: vi.fn() } as any);
    component.documentId = 42;
    component.versions = versions;
    component.ngOnChanges();

    expect(component.oldVersionId).toBe(11);
    expect(component.newVersionId).toBe(12);
    component.compare();
    expect(compareVersions).toHaveBeenCalledWith(42, 11, 12);
  });

  it('не отправляет запрос, если порядок версий перепутан', () => {
    const compareVersions = vi.fn();
    const component = new DocumentVersionComparisonComponent(
      { compareVersions } as any, { markForCheck: vi.fn() } as any);
    component.documentId = 42;
    component.versions = versions;
    component.oldVersionId = 12;
    component.newVersionId = 11;

    component.compare();
    expect(compareVersions).not.toHaveBeenCalled();
    expect(component.errorMessage).toContain('раннюю версию');
  });
});
