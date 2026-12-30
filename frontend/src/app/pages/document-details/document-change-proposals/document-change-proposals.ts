import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnInit, Output, SimpleChanges } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { finalize, firstValueFrom } from 'rxjs';
import { DocumentVersion } from '../../../core/versioning/document-version.service';
import { DocumentChangeProposal, DocumentChangeProposalService } from '../../../core/versioning/document-change-proposal.service';
import { downloadChangeProposalsReport } from './change-proposals-report';

/** показывает правки к страницам PDF и решения специалистов по ним. */
@Component({
  selector: 'app-document-change-proposals', standalone: true, imports: [FormsModule, DatePipe],
  templateUrl: './document-change-proposals.html', styleUrl: './document-change-proposals.scss'
})
export class DocumentChangeProposalsComponent implements OnInit, OnChanges {
  @Input({ required: true }) documentId!: number;
  @Input() versions: DocumentVersion[] = [];
  @Input() currentFileId: number | null = null;
  @Input() canPropose = false;
  @Input() canDecide = false;
  @Output() pageRequested = new EventEmitter<{ versionId: number; pageNumber: number }>();
  @Output() changed = new EventEmitter<void>();

  items: DocumentChangeProposal[] = [];
  pageNumber = 1;
  originalText = '';
  proposedText = '';
  reason = '';
  decisionComments: Record<number, string> = {};
  loading = false;
  saving = false;
  savingDecisionId: number | null = null;
  exporting = false;
  errorMessage = '';
  successMessage = '';

  constructor(private readonly api: DocumentChangeProposalService,
              private readonly changeDetectorRef: ChangeDetectorRef) { }

  ngOnInit(): void { this.load(); }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['currentFileId'] && !changes['currentFileId'].firstChange) this.load();
  }

  get currentVersion(): DocumentVersion | undefined {
    return this.versions.find(version => version.currentVersion);
  }

  /** загружает все предложения, включая привязанные к старым редакциям. */
  load(): void {
    if (!this.documentId || this.loading) return;
    this.loading = true;
    this.errorMessage = '';
    this.api.list(this.documentId).pipe(finalize(() => {
      this.loading = false;
      this.changeDetectorRef.markForCheck();
    })).subscribe({
      next: items => { this.items = items; this.changeDetectorRef.markForCheck(); },
      error: () => { this.errorMessage = 'Не удалось загрузить правки документа.'; }
    });
  }

  /** сохраняет предложенную формулировку для текущей редакции PDF. */
  submit(): void {
    if (!this.canPropose || this.saving) return;
    const version = this.currentVersion;
    if (!version) {
      this.errorMessage = 'Обновите карточку: текущая версия PDF пока не загружена.';
      return;
    }
    const originalText = this.originalText.trim();
    const proposedText = this.proposedText.trim();
    const reason = this.reason.trim();
    if (!Number.isInteger(this.pageNumber) || this.pageNumber < 1 || this.pageNumber > 1000
        || !originalText || !proposedText || !reason) {
      this.errorMessage = 'Укажите страницу, исходный текст, новую формулировку и причину.';
      return;
    }
    if (originalText.length > 2000 || proposedText.length > 4000 || reason.length > 1000) {
      this.errorMessage = 'Сократите текст правки или пояснения.';
      return;
    }
    this.saving = true;
    this.errorMessage = '';
    this.successMessage = '';
    this.api.create(this.documentId, {
      versionId: version.versionId, pageNumber: this.pageNumber,
      originalText, proposedText, reason
    }).pipe(finalize(() => {
      this.saving = false; this.changeDetectorRef.markForCheck();
    })).subscribe({
      next: () => {
        this.originalText = '';
        this.proposedText = '';
        this.reason = '';
        this.successMessage = 'Правка отправлена на рассмотрение.';
        this.changed.emit();
        this.load();
      },
      error: () => { this.errorMessage = 'Не удалось сохранить правку. Обновите карточку и проверьте редакцию PDF.'; }
    });
  }

  /** принимает или отклоняет предложение один раз. */
  review(id: number, decision: 'ACCEPTED' | 'REJECTED'): void {
    if (!this.canDecide || this.savingDecisionId !== null) return;
    const comment = (this.decisionComments[id] ?? '').trim();
    if (decision === 'REJECTED' && !comment) {
      this.errorMessage = 'При отклонении правки укажите причину.';
      return;
    }
    if (comment.length > 1000) {
      this.errorMessage = 'Комментарий к решению слишком длинный.';
      return;
    }
    this.savingDecisionId = id;
    this.errorMessage = '';
    this.successMessage = '';
    this.api.decide(this.documentId, id, { decision, comment: comment || null })
      .pipe(finalize(() => {
        this.savingDecisionId = null; this.changeDetectorRef.markForCheck();
      })).subscribe({
        next: updated => {
          this.items = this.items.map(item => item.id === id ? updated : item);
          this.successMessage = decision === 'ACCEPTED' ? 'Правка принята.' : 'Правка отклонена.';
          this.changed.emit();
          this.changeDetectorRef.markForCheck();
        },
        error: () => { this.errorMessage = 'Не удалось сохранить решение. Обновите карточку.'; }
      });
  }

  statusLabel(status: DocumentChangeProposal['status']): string {
    return { PENDING: 'На рассмотрении', ACCEPTED: 'Принята', REJECTED: 'Отклонена' }[status];
  }

  openPage(item: DocumentChangeProposal): void {
    this.pageRequested.emit({ versionId: item.versionId, pageNumber: item.pageNumber });
  }

  async exportPdf(): Promise<void> {
    if (this.exporting || !this.items.length) return;
    this.exporting = true;
    this.errorMessage = '';
    try {
      const currentItems = await firstValueFrom(this.api.list(this.documentId));
      this.items = currentItems;
      await downloadChangeProposalsReport(this.documentId, currentItems);
    } catch {
      this.errorMessage = 'Не удалось сформировать PDF-реестр правок.';
    } finally {
      this.exporting = false;
      this.changeDetectorRef.markForCheck();
    }
  }
}
