import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnInit, Output, SimpleChanges } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { finalize } from 'rxjs';
import { ContractObligation, ContractObligationService, ObligationKind } from './contract-obligation.service';

/** показывает найденные в PDF сроки и решения специалиста по ним. */
@Component({
  selector: 'app-contract-obligations', standalone: true, imports: [FormsModule],
  templateUrl: './contract-obligations.html', styleUrl: './contract-obligations.scss'
})
export class ContractObligationsComponent implements OnInit, OnChanges {
  @Input({ required: true }) documentId!: number;
  @Input() canReview = false;
  @Input() currentFileId: number | null = null;
  @Output() pageRequested = new EventEmitter<number>();

  obligations: ContractObligation[] = [];
  editedDates: Record<number, string> = {};
  supersedesIds: Record<number, number | null> = {};
  loading = false;
  savingId: number | null = null;
  errorMessage = '';
  successMessage = '';

  constructor(private readonly api: ContractObligationService,
              private readonly router: Router,
              private readonly changeDetectorRef: ChangeDetectorRef) { }

  ngOnInit(): void { this.load(); }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['currentFileId'] && !changes['currentFileId'].firstChange) this.load();
  }

  /** повторно загружает предложения после анализа, связи или нового PDF. */
  load(): void {
    if (!this.documentId || this.loading) return;
    this.loading = true;
    this.errorMessage = '';
    this.api.list(this.documentId).pipe(finalize(() => {
      this.loading = false;
      this.changeDetectorRef.markForCheck();
    })).subscribe({
      next: items => {
        this.obligations = items;
        for (const item of items) {
          if (!(item.id in this.editedDates)) this.editedDates[item.id] = item.dueDate ?? '';
          if (!(item.id in this.supersedesIds)) this.supersedesIds[item.id] = null;
        }
        this.changeDetectorRef.markForCheck();
      },
      error: () => { this.errorMessage = 'Не удалось загрузить сроки договора.'; }
    });
  }

  /** подтверждает проверенную дату, а для допсоглашения — выбранный старый срок. */
  confirm(id: number): void {
    const item = this.obligations.find(value => value.id === id);
    if (!item || !this.canReview || item.status !== 'PROPOSED' || !item.currentFile || this.savingId) return;
    const dueDate = this.editedDates[id] ?? '';
    if (!this.isRealDate(dueDate)) {
      this.errorMessage = 'Проверьте и укажите календарную дату исполнения.';
      return;
    }
    this.savingId = id;
    this.errorMessage = '';
    this.successMessage = '';
    this.api.confirm(item.sourceDocumentId, id, {
      dueDate, supersedesId: this.supersedesIds[id] ?? null
    }).pipe(finalize(() => {
      this.savingId = null;
      this.changeDetectorRef.markForCheck();
    })).subscribe({
      next: () => { this.successMessage = 'Срок подтверждён. Задача создана.'; this.load(); },
      error: () => { this.errorMessage = 'Не удалось подтвердить срок. Обновите карточку и проверьте права доступа.'; }
    });
  }

  reject(item: ContractObligation): void {
    if (!this.canReview || item.status !== 'PROPOSED' || !item.currentFile || this.savingId) return;
    this.savingId = item.id;
    this.api.reject(item.sourceDocumentId, item.id).pipe(finalize(() => {
      this.savingId = null; this.changeDetectorRef.markForCheck();
    })).subscribe({
      next: () => { this.successMessage = 'Предложение отклонено.'; this.load(); },
      error: () => { this.errorMessage = 'Не удалось отклонить предложение.'; }
    });
  }

  complete(item: ContractObligation): void {
    if (!this.canReview || item.status !== 'CONFIRMED' || item.completedAt || this.savingId) return;
    this.savingId = item.id;
    this.api.complete(item.sourceDocumentId, item.id).pipe(finalize(() => {
      this.savingId = null; this.changeDetectorRef.markForCheck();
    })).subscribe({
      next: () => { this.successMessage = 'Исполнение отмечено.'; this.load(); },
      error: () => { this.errorMessage = 'Не удалось отметить исполнение.'; }
    });
  }

  replacementOptions(item: ContractObligation): ContractObligation[] {
    if (item.sourceDocumentId === item.contractDocumentId) return [];
    return this.obligations.filter(value => value.id !== item.id
      && value.kind === item.kind && value.status === 'CONFIRMED'
      && value.currentFile && !value.completedAt);
  }

  openSource(item: ContractObligation): void {
    if (!item.currentFile) return;
    if (item.sourceDocumentId === this.documentId) this.pageRequested.emit(item.pageNumber);
    else void this.router.navigate(['/documents', item.sourceDocumentId],
      { queryParams: { page: item.pageNumber } });
  }

  label(kind: ObligationKind): string {
    return { PAYMENT: 'Оплата', DELIVERY: 'Поставка', VALIDITY: 'Срок действия' }[kind];
  }

  private isRealDate(value: string): boolean {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
    const date = new Date(`${value}T12:00:00Z`);
    return !Number.isNaN(date.getTime()) && date.toISOString().slice(0, 10) === value;
  }
}
