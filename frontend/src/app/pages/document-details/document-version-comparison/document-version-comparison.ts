import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, Output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { finalize } from 'rxjs';
import {
  DocumentVersion, DocumentVersionService, VersionComparison,
  VersionMetadataChange
} from '../../../core/versioning/document-version.service';

/** показывает отличия редакций договора и предлагает проверить новые реквизиты. */
@Component({
  selector: 'app-document-version-comparison',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './document-version-comparison.html',
  styleUrl: './document-version-comparison.scss'
})
export class DocumentVersionComparisonComponent implements OnChanges {
  @Input({ required: true }) documentId!: number;
  @Input({ required: true }) versions: DocumentVersion[] = [];
  @Input() canEditMetadata = false;
  @Output() suggestionSelected = new EventEmitter<VersionMetadataChange>();

  oldVersionId: number | null = null;
  newVersionId: number | null = null;
  comparison: VersionComparison | null = null;
  loading = false;
  errorMessage = '';
  visibleCount = 30;

  constructor(private readonly versionService: DocumentVersionService,
              private readonly changeDetectorRef: ChangeDetectorRef) {}

  ngOnChanges(): void {
    const ids = this.versions.map(version => version.versionId);
    if (!ids.includes(this.oldVersionId ?? -1) || !ids.includes(this.newVersionId ?? -1)) {
      this.newVersionId = this.versions[0]?.versionId ?? null;
      this.oldVersionId = this.versions[1]?.versionId ?? null;
      this.comparison = null;
    }
  }

  selectionChanged(): void {
    this.comparison = null;
    this.errorMessage = '';
  }

  /** запрашивает сравнение только после выбора двух разных редакций. */
  compare(): void {
    if (this.loading || this.oldVersionId === null || this.newVersionId === null) {
      return;
    }
    const old = this.versions.find(version => version.versionId === this.oldVersionId);
    const newer = this.versions.find(version => version.versionId === this.newVersionId);
    if (!old || !newer || old.versionNumber >= newer.versionNumber) {
      this.errorMessage = 'Сначала выберите раннюю версию, затем более позднюю.';
      return;
    }
    this.loading = true;
    this.errorMessage = '';
    this.comparison = null;
    this.versionService.compareVersions(this.documentId, old.versionId, newer.versionId)
      .pipe(finalize(() => {
        this.loading = false;
        this.changeDetectorRef.markForCheck();
      }))
      .subscribe({
        next: result => {
          this.comparison = result;
          this.visibleCount = 30;
          this.changeDetectorRef.markForCheck();
        },
        error: (error: HttpErrorResponse) => {
          this.errorMessage = error.error?.message
            || error.error?.detail
            || 'Не удалось сравнить версии. Проверьте доступность AI-сервиса и текст PDF.';
          this.changeDetectorRef.markForCheck();
        }
      });
  }

  /** открывает страницу именно той версии PDF, которой принадлежит фрагмент. */
  openPage(versionId: number, page: number): void {
    const opened = window.open('', '_blank');
    if (!opened) {
      this.errorMessage = 'Браузер заблокировал открытие PDF. Разрешите всплывающие окна для DocFlow.';
      return;
    }
    opened.document.title = 'Загрузка PDF…';
    this.versionService.getVersionFile(this.documentId, versionId).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        opened.location.href = `${url}#page=${page}`;
        window.setTimeout(() => URL.revokeObjectURL(url), 120000);
      },
      error: () => {
        opened.close();
        this.errorMessage = 'Не удалось открыть страницу выбранной версии.';
        this.changeDetectorRef.markForCheck();
      }
    });
  }

  selectedVersion(id: number): DocumentVersion | undefined {
    return this.versions.find(version => version.versionId === id);
  }

  riskLabel(level: string): string {
    switch (level) {
      case 'HIGH': return 'Высокий риск';
      case 'MEDIUM': return 'Средний риск';
      case 'LOW': return 'Низкий риск';
      default: return 'Риск не определён';
    }
  }
}
