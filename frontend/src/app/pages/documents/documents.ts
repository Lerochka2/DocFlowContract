import { inject as injectPreferences } from '@angular/core';
import { UiPreferencesService } from '../../core/settings/ui-preferences.service';
import {
  ChangeDetectorRef,
  Component,
  OnInit,
  OnDestroy
} from '@angular/core';

import {
  FormsModule
} from '@angular/forms';

import {
  HttpErrorResponse
} from '@angular/common/http';

import {
  Router
} from '@angular/router';

import {
  catchError,
  concatMap,
  finalize,
  from,
  map,
  of,
  switchMap,
  toArray,
  timer,
  Subscription
} from 'rxjs';

import {
  WorkspaceDocument,
  WorkspaceDocumentBatch,
  WorkspaceDocumentBatchItem,
  DocumentSavedView,
  WorkspaceService
} from '../../core/workspace/workspace.service';

import {
  AuthService
} from '../../core/auth/auth.service';

/** хранит результат удаления документа. */
interface DeleteResult {
  documentId: number;
  success: boolean;
  message: string | null;
}

/** хранит итог загрузки и последующей обработки документа. */
interface UploadFlowResult {
  documentId: number;
  duplicate: boolean;
  analysisSucceeded: boolean;
}

/** показывает список документов, загрузку, поиск и действия над ними. */
@Component({
  selector: 'app-documents',
  standalone: true,
  imports: [
    FormsModule
  ],
  templateUrl: './documents.html',
  styleUrl: './documents.scss'
})
export class Documents implements OnInit, OnDestroy {
  readonly uiPreferences = injectPreferences(UiPreferencesService);

  documents: WorkspaceDocument[] = [];

  selectedDocumentIds =
    new Set<number>();

  query = '';
  selectedType = '';
  selectedStatus = '';
  selectedExpirationStatus = '';
  page = 0;
  readonly pageSize = 25;
  totalDocuments = 0;
  savedViews: DocumentSavedView[] = [];
  selectedSavedViewId: number | null = null;
  savedViewName = '';
  viewMessage = '';
  private searchRequestId = 0;

  loading = true;
  uploading = false;
  deleting = false;

  errorMessage = '';
  uploadMessage = '';
  uploadErrorMessage = '';
  batch: WorkspaceDocumentBatch | null = null;
  recentBatches: WorkspaceDocumentBatch[] = [];
  batchConnectionError = '';
  private batchPolling: Subscription | null = null;
  deleteMessage = '';
  deleteErrorMessage = '';

  constructor(
    private readonly workspaceService: WorkspaceService,
    private readonly authService: AuthService,
    private readonly router: Router,
    private readonly changeDetectorRef: ChangeDetectorRef
  ) {
  }

  ngOnInit(): void {
    this.loadDocuments();
    this.loadSavedViews();
    if (this.canManageDocuments) this.restoreRecentBatch();
  }

  ngOnDestroy(): void {
    this.batchPolling?.unsubscribe();
  }

  private get currentRole(): string | null {

    return this.authService
      .getCurrentUser()
      ?.role
      ?? null;
  }


  get canManageDocuments(): boolean {

    return (
      this.currentRole === 'ADMIN'
      ||
      this.currentRole === 'DOCUMENT_OPERATOR'
    );
  }


  get documentsListTitle(): string {

    return this.canManageDocuments
      ? 'Все документы'
      : 'Мои документы';
  }

  get pageCount(): number {
    return Math.ceil(this.totalDocuments / this.pageSize);
  }

  applyFilters(): void {
    this.page = 0;
    this.loadDocuments();
  }

  /** обновляет список документов с учётом выбранных фильтров. */
  loadDocuments(): void {

    const requestId = this.searchRequestId = (this.searchRequestId ?? 0) + 1;
    this.loading = true;
    this.errorMessage = '';

    this.workspaceService
      .getDocumentPage(
        this.query,
        this.selectedType,
        this.selectedStatus,
        this.selectedExpirationStatus,
        this.page,
        this.pageSize
      )
      .subscribe({

        next: result => {
          if (requestId !== this.searchRequestId) return;

          this.documents =
            result.items;
          this.totalDocuments = result.total;
          this.page = result.page;

          this.selectedDocumentIds
            .clear();

          this.loading = false;

          this.changeDetectorRef
            .markForCheck();
        },

        error: (
          error: HttpErrorResponse
        ) => {
          if (requestId !== this.searchRequestId) return;

          this.loading = false;

          if (error.status === 0) {

            this.errorMessage =
              'Не удалось подключиться к серверу DocFlow.';

          } else {

            this.errorMessage =
              'Не удалось загрузить документы.';
          }

          this.changeDetectorRef
            .markForCheck();
        }
      });
  }

  resetFilters(): void {

    this.query = '';
    this.selectedType = '';
    this.selectedStatus = '';
    this.selectedExpirationStatus = '';
    this.selectedSavedViewId = null;
    this.page = 0;

    this.loadDocuments();
  }

  previousPage(): void {
    if (this.page <= 0 || this.loading) return;
    this.page--;
    this.loadDocuments();
  }

  nextPage(): void {
    if (this.loading || (this.page + 1) * this.pageSize >= this.totalDocuments) return;
    this.page++;
    this.loadDocuments();
  }

  loadSavedViews(): void {
    this.workspaceService.getDocumentSavedViews().subscribe({
      next: views => { this.savedViews = views; this.changeDetectorRef.markForCheck(); },
      error: () => { this.viewMessage = 'Не удалось загрузить сохранённые фильтры.';
        this.changeDetectorRef.markForCheck(); }
    });
  }

  applySavedView(): void {
    const view = this.savedViews.find(item => item.id === this.selectedSavedViewId);
    if (!view) return;
    this.query = view.query ?? '';
    this.selectedType = view.type ?? '';
    this.selectedStatus = view.status ?? '';
    this.selectedExpirationStatus = view.expirationStatus ?? '';
    this.applyFilters();
  }

  saveCurrentView(): void {
    const name = this.savedViewName.trim();
    if (!name || name.length > 80) {
      this.viewMessage = 'Введите название до 80 символов.';
      return;
    }
    this.workspaceService.saveDocumentView({
      name, query: this.query.trim() || null, type: this.selectedType || null,
      status: this.selectedStatus || null,
      expirationStatus: this.selectedExpirationStatus || null
    }).subscribe({
      next: view => {
        this.savedViews = [...this.savedViews, view].sort((a, b) => a.name.localeCompare(b.name));
        this.selectedSavedViewId = view.id;
        this.savedViewName = '';
        this.viewMessage = 'Фильтр сохранён.';
        this.changeDetectorRef.markForCheck();
      },
      error: () => { this.viewMessage = 'Не удалось сохранить фильтр.';
        this.changeDetectorRef.markForCheck(); }
    });
  }

  deleteSelectedView(): void {
    if (this.selectedSavedViewId == null) return;
    const id = this.selectedSavedViewId;
    this.workspaceService.deleteDocumentView(id).subscribe({
      next: () => {
        this.savedViews = this.savedViews.filter(view => view.id !== id);
        this.selectedSavedViewId = null;
        this.viewMessage = 'Фильтр удалён.';
        this.changeDetectorRef.markForCheck();
      },
      error: () => { this.viewMessage = 'Не удалось удалить фильтр.';
        this.changeDetectorRef.markForCheck(); }
    });
  }

  openDocument(
    documentId: number,
    pageNumber?: number | null
  ): void {

    if (this.deleting) {
      return;
    }

    const route = ['/documents', documentId];
    void (pageNumber
      ? this.router.navigate(route, { queryParams: { page: pageNumber } })
      : this.router.navigate(route));
  }

  isDocumentSelected(
    documentId: number
  ): boolean {

    return this.selectedDocumentIds
      .has(documentId);
  }

  isDocumentDeletable(
    document: WorkspaceDocument
  ): boolean {

    return (
      this.canManageDocuments
      &&
      document.status
        !== 'SENT_TO_SED'
    );
  }

  toggleDocumentSelection(
    document: WorkspaceDocument,
    event: Event
  ): void {

    const checkbox =
      event.target as HTMLInputElement;

    if (
      !this.isDocumentDeletable(
        document
      )
    ) {

      checkbox.checked = false;
      return;
    }

    if (checkbox.checked) {

      this.selectedDocumentIds
        .add(
          document.documentId
        );

    } else {

      this.selectedDocumentIds
        .delete(
          document.documentId
        );
    }

    this.deleteMessage = '';
    this.deleteErrorMessage = '';

    this.changeDetectorRef
      .markForCheck();
  }

  toggleSelectAll(
    event: Event
  ): void {

    const checkbox =
      event.target as HTMLInputElement;

    this.selectedDocumentIds
      .clear();

    if (!this.canManageDocuments) {

      checkbox.checked = false;

      return;
    }

    if (checkbox.checked) {

      for (
        const document of this.documents
      ) {

        if (
          this.isDocumentDeletable(
            document
          )
        ) {

          this.selectedDocumentIds
            .add(
              document.documentId
            );
        }
      }
    }

    this.changeDetectorRef
      .markForCheck();
  }

  get allDeletableSelected(): boolean {

    const deletable =
      this.documents.filter(
        document =>
          this.isDocumentDeletable(
            document
          )
      );

    return (
      deletable.length > 0
      &&
      deletable.every(
        document =>
          this.selectedDocumentIds
            .has(
              document.documentId
            )
      )
    );
  }

  get selectedCount(): number {

    return this.selectedDocumentIds.size;
  }

  deleteSelectedDocuments(): void {

    if (!this.canManageDocuments) {
      return;
    }

    const ids =
      Array.from(
        this.selectedDocumentIds
      );

    if (
      ids.length === 0
    ) {
      return;
    }

    const confirmed =
      window.confirm(
        ids.length === 1
          ? 'Удалить выбранный документ? Это действие нельзя отменить.'
          : `Удалить выбранные документы (${ids.length})? Это действие нельзя отменить.`
      );

    if (!confirmed) {
      return;
    }

    this.deleting = true;

    this.deleteMessage = '';
    this.deleteErrorMessage = '';

    from(ids)
      .pipe(

        concatMap(
          documentId =>
            this.workspaceService
              .deleteDocument(
                documentId
              )
              .pipe(

                map(
                  () => ({
                    documentId,
                    success: true,
                    message: null
                  }) as DeleteResult
                ),

                catchError(
                  (
                    error: HttpErrorResponse
                  ) => of({
                    documentId,
                    success: false,
                    message:
                      this.extractDeleteErrorMessage(
                        error
                      )
                  } as DeleteResult)
                )
              )
        ),

        toArray(),

        finalize(
          () => {

            this.deleting = false;

            this.changeDetectorRef
              .markForCheck();
          }
        )
      )
      .subscribe(
        results => {

          const deleted =
            results.filter(
              result =>
                result.success
            );

          const failed =
            results.filter(
              result =>
                !result.success
            );

          if (
            deleted.length > 0
          ) {

            this.deleteMessage =
              deleted.length === 1
                ? 'Документ удалён.'
                : `Удалено документов: ${deleted.length}.`;
          }

          if (
            failed.length > 0
          ) {

            this.deleteErrorMessage =
              failed
                .map(
                  result =>
                    `ID ${result.documentId}: ${result.message ?? 'не удалось удалить'}`
                )
                .join(' ');
          }

          this.loadDocuments();
        }
      );
  }

  /** проверяет выбранный PDF перед загрузкой. */
  onFileSelected(
    event: Event
  ): void {

    const input =
      event.target as HTMLInputElement;

    if (!this.canManageDocuments) {

      input.value = '';

      return;
    }

    const files = Array.from(input.files ?? []);

    input.value = '';

    if (this.uploading || files.length === 0) return;

    if (files.length > 10) {
      this.uploadErrorMessage = 'За один раз можно выбрать не больше 10 PDF.';
      this.changeDetectorRef.markForCheck();
      return;
    }

    if (files.length > 1) {
      this.uploadBatch(files);
      return;
    }

    this.batch = null;
    this.batchPolling?.unsubscribe();

    const file = files[0];

    if (!file) {
      return;
    }

    this.uploadMessage = '';
    this.uploadErrorMessage = '';

    const extension =
      file.name
        .split('.')
        .pop()
        ?.toLowerCase();

    const allowedExtensions =
      [
        'pdf'
      ];

    if (
      !extension
      ||
      !allowedExtensions
        .includes(
          extension
        )
    ) {

      this.uploadErrorMessage =
        'Можно загружать только PDF-файлы.';

      this.changeDetectorRef
        .markForCheck();

      return;
    }

    const maxFileSize =
      20 * 1024 * 1024;

    if (
      file.size
      > maxFileSize
    ) {

      this.uploadErrorMessage =
        'Размер файла не должен превышать 20 МБ.';

      this.changeDetectorRef
        .markForCheck();

      return;
    }

    this.uploadAndAnalyze(
      file
    );
  }

  /** сервер продолжает пакет после закрытия вкладки; страница только показывает его статус. */
  private uploadBatch(files: File[]): void {
    this.uploadMessage = '';
    this.uploadErrorMessage = '';
    this.uploading = true;
    this.changeDetectorRef.markForCheck();
    this.workspaceService.createDocumentBatch(files).subscribe({
      next: batch => {
        this.uploading = false;
        this.batch = batch;
        this.batchConnectionError = '';
        this.recentBatches = [batch, ...this.recentBatches.filter(item => item.id !== batch.id)].slice(0, 10);
        this.uploadMessage = 'Пакет принят сервером. Обработка продолжится после закрытия страницы.';
        this.startBatchPolling(batch.id);
        this.changeDetectorRef.markForCheck();
      },
      error: () => {
        this.uploading = false;
        this.uploadErrorMessage = 'Не удалось передать пакет серверу. Проверьте соединение и повторите загрузку.';
        this.changeDetectorRef.markForCheck();
      }
    });
  }

  private restoreRecentBatch(): void {
    this.workspaceService.getRecentDocumentBatches().subscribe({
      next: batches => {
        this.recentBatches = batches;
        if (this.uploading || this.batch) return;
        this.batch = batches[0] ?? null;
        if (this.batch && this.batch.completed < this.batch.total) this.startBatchPolling(this.batch.id);
        this.changeDetectorRef.markForCheck();
      },
      error: () => { this.batchConnectionError = 'История пакетов временно недоступна.'; }
    });
  }

  showBatch(id: number): void {
    this.batchPolling?.unsubscribe();
    this.workspaceService.getDocumentBatch(id).subscribe({
      next: batch => {
        this.batch = batch;
        if (batch.completed < batch.total) this.startBatchPolling(id);
        this.changeDetectorRef.markForCheck();
      },
      error: () => { this.batchConnectionError = 'Не удалось открыть пакет.'; }
    });
  }

  private startBatchPolling(id: number): void {
    this.batchPolling?.unsubscribe();
    this.batchPolling = timer(0, 2500).pipe(
      switchMap(() => this.workspaceService.getDocumentBatch(id).pipe(
        catchError(() => {
          this.batchConnectionError = 'Связь прервана. Повторяем получение статуса…';
          return of(null);
        })
      ))
    ).subscribe(batch => {
      if (!batch) return;
      this.batchConnectionError = '';
      this.batch = batch;
      this.recentBatches = this.recentBatches.map(item => item.id === batch.id ? batch : item);
      this.changeDetectorRef.markForCheck();
      if (batch.completed >= batch.total) {
        this.batchPolling?.unsubscribe();
        this.loadDocuments();
      }
    });
  }

  retryBatchItem(item: WorkspaceDocumentBatchItem): void {
    if (!this.batch) return;
    this.workspaceService.retryDocumentBatchItem(this.batch.id, item.id).subscribe({
      next: batch => { this.batch = batch; this.startBatchPolling(batch.id); },
      error: () => { this.batchConnectionError = 'Не удалось повторить анализ файла.'; }
    });
  }

  /** после загрузки PDF запускает его AI-обработку. */
  private uploadAndAnalyze(
    file: File
  ): void {

    if (!this.canManageDocuments) {
      return;
    }

    this.uploading = true;

    this.uploadMessage =
      `Проверяем файл «${file.name}»...`;

    this.uploadErrorMessage = '';

    this.changeDetectorRef
      .markForCheck();

    this.workspaceService
      .uploadDocument(file)
      .pipe(

        switchMap(
          uploadResponse => {

            if (
              uploadResponse
                .duplicateDetected
            ) {

              return of({
                documentId:
                  uploadResponse
                    .documentId,

                duplicate:
                  true,

                analysisSucceeded:
                  true
              } as UploadFlowResult);
            }

            this.uploadMessage =
              'Файл загружен. Запускаем AI-анализ...';

            this.changeDetectorRef
              .markForCheck();

            return this.workspaceService
              .analyzeDocument(
                uploadResponse
                  .documentId
              )
              .pipe(

                map(
                  () => ({
                    documentId:
                      uploadResponse
                        .documentId,

                    duplicate:
                      false,

                    analysisSucceeded:
                      true
                  }) as UploadFlowResult
                ),

                catchError(
                  () => of({
                    documentId:
                      uploadResponse
                        .documentId,

                    duplicate:
                      false,

                    analysisSucceeded:
                      false
                  } as UploadFlowResult)
                )
              );
          }
        ),

        finalize(
          () => {

            this.uploading = false;

            this.changeDetectorRef
              .markForCheck();
          }
        )
      )
      .subscribe({

        next: result => {

          if (result.duplicate) {

            this.uploadMessage = '';

            window.alert(
              'Такой файл уже существует в DocFlow.\n\n'
              + `Документ ID ${result.documentId} будет открыт. `
              + 'Новая копия не создана.'
            );

            void this.router.navigate(
              [
                '/documents',
                result.documentId
              ]
            );

            return;
          }

          if (
            result.analysisSucceeded
          ) {

            this.uploadMessage =
              'Документ успешно загружен и проанализирован.';

            if (!this.uiPreferences.preferences().openAfterUpload) { this.loadDocuments(); return; }

            this.changeDetectorRef
              .markForCheck();

            void this.router.navigate(
              [
                '/documents',
                result.documentId
              ]
            );

            return;
          }

          this.uploadMessage =
            'Документ загружен, но AI-анализ завершился с ошибкой.';

          this.loadDocuments();

          this.changeDetectorRef
            .markForCheck();
        },

        error: (
          error: HttpErrorResponse
        ) => {

          this.uploadMessage = '';

          this.uploadErrorMessage =
            this.getUploadErrorMessage(
              error
            );

          this.changeDetectorRef
            .markForCheck();
        }
      });
  }

  private getUploadErrorMessage(
    error: HttpErrorResponse
  ): string {

    if (
      error.status === 0
    ) {

      return 'Не удалось подключиться к серверу DocFlow.';
    }

    if (
      error.status === 413
    ) {

      return 'Файл слишком большой.';
    }

    if (
      error.status === 400
    ) {

      return this.extractBackendMessage(
        error
      ) ?? 'Сервер отклонил загружаемый файл.';
    }

    return 'Не удалось загрузить документ.';
  }

  private extractDeleteErrorMessage(
    error: HttpErrorResponse
  ): string {

    if (
      error.status === 0
    ) {

      return 'сервер DocFlow недоступен';
    }

    return this.extractBackendMessage(
      error
    ) ?? (
      error.status === 409
        ? 'документ нельзя удалить из-за связанных данных'
        : 'не удалось удалить документ'
    );
  }

  private extractBackendMessage(
    error: HttpErrorResponse
  ): string | null {

    if (
      typeof error.error
        === 'string'
      &&
      error.error.trim()
    ) {

      return error.error;
    }

    if (
      error.error
      &&
      typeof error.error
        === 'object'
    ) {

      const errorObject =
        error.error as {
          message?: unknown;
          detail?: unknown;
          error?: unknown;
        };

      if (
        typeof errorObject.message
          === 'string'
      ) {

        return errorObject.message;
      }

      if (
        typeof errorObject.detail
          === 'string'
      ) {

        return errorObject.detail;
      }

      if (
        typeof errorObject.error
          === 'string'
      ) {

        return errorObject.error;
      }
    }

    return null;
  }

  getDocumentTypeLabel(
    type: string | null
  ): string {

    switch (type) {

      case 'CONTRACT':
        return 'Договор';

      case 'APPENDIX':
        return 'Приложение';

      case 'AMENDMENT_CHANGE':
        return 'Доп. соглашение — изменение';

      case 'AMENDMENT_PROLONGATION':
        return 'Доп. соглашение — продление';

      default:
        return 'Не определён';
    }
  }

  getExpirationLabel(
    document: WorkspaceDocument
  ): string {

    if (
      document.documentType !== 'CONTRACT'
    ) {
      return '';
    }

    const days =
      document.daysUntilExpiration;

    switch (
      document.expirationStatus
    ) {

      case 'ACTIVE':

        if (
          days === null
          ||
          days === undefined
        ) {
          return 'Действует';
        }

        return `Действует · ${days} ${this.getDaysWord(days)}`;

      case 'EXPIRING_SOON':

        if (days === 0) {
          return 'Истекает сегодня';
        }

        if (
          days === null
          ||
          days === undefined
        ) {
          return 'Скоро истекает';
        }

        return `Истекает · ${days} ${this.getDaysWord(days)}`;

      case 'EXPIRED':

        if (
          days === null
          ||
          days === undefined
        ) {
          return 'Срок истёк';
        }

        const daysAgo =
          Math.abs(days);

        return `Истёк · ${daysAgo} ${this.getDaysWord(daysAgo)} назад`;

      case 'NOT_SPECIFIED':
        return 'Срок не указан';

      default:
        return '';
    }
  }


  getExpirationClass(
    status: string | null
  ): string {

    switch (status) {

      case 'ACTIVE':
        return 'active';

      case 'EXPIRING_SOON':
        return 'expiring';

      case 'EXPIRED':
        return 'expired';

      default:
        return 'unspecified';
    }
  }


  private getDaysWord(
    value: number
  ): string {

    const absolute =
      Math.abs(value);

    const lastTwo =
      absolute % 100;

    const last =
      absolute % 10;

    if (
      lastTwo >= 11
      &&
      lastTwo <= 14
    ) {
      return 'дней';
    }

    if (last === 1) {
      return 'день';
    }

    if (
      last >= 2
      &&
      last <= 4
    ) {
      return 'дня';
    }

    return 'дней';
  }


  getStatusLabel(
    status: string | null
  ): string {

    switch (status) {

      case 'UPLOADED':
        return 'Загружен';

      case 'AI_PROCESSING':
        return 'AI-анализ';

      case 'REVIEW_REQUIRED':
        return 'Требует проверки';

      case 'LINK_REQUIRED':
        return 'Требует привязки';

      case 'LINKED':
        return 'Связан с договором';

      case 'VERIFIED':
        return 'Проверен';

      case 'APPROVED':
        return 'Согласован';

      case 'RETURNED_FOR_CORRECTION':
        return 'На доработке';

      case 'REJECTED':
        return 'Отклонён';

      case 'READY_FOR_SED':
        return 'Готов к отправке';

      case 'SENT_TO_SED':
        return 'Отправлен в СЭД';

      case 'PROCESSING_FAILED':
        return 'Ошибка обработки';

      case 'SED_ERROR':
        return 'Ошибка СЭД';

      case 'ARCHIVED':
        return 'В архиве';

      default:
        return status || 'Неизвестно';
    }
  }

  getStatusClass(
    status: string | null
  ): string {

    switch (status) {

      case 'SENT_TO_SED':
      case 'VERIFIED':
      case 'APPROVED':
      case 'READY_FOR_SED':
        return 'green';

      case 'LINK_REQUIRED':
      case 'RETURNED_FOR_CORRECTION':
        return 'orange';

      case 'REVIEW_REQUIRED':
      case 'REJECTED':
      case 'PROCESSING_FAILED':
      case 'SED_ERROR':
        return 'red';

      case 'LINKED':
      case 'UPLOADED':
      case 'AI_PROCESSING':
        return 'violet';

      case 'ARCHIVED':
        return 'neutral';

      default:
        return 'neutral';
    }
  }

  getDocumentName(
    document: WorkspaceDocument
  ): string {

    return document.originalName
      ?? `Документ #${document.documentId}`;
  }

  getDate(
    document: WorkspaceDocument
  ): string {

    const value =
      document.documentDate
      ?? document.createdAt;

    if (!value) {
      return '—';
    }

    const datePart =
      value.substring(
        0,
        10
      );

    const match =
      /^(\d{4})-(\d{2})-(\d{2})$/
        .exec(
          datePart
        );

    if (!match) {
      return value;
    }

    return `${match[3]}.${match[2]}.${match[1]}`;
  }

  getAmount(
    document: WorkspaceDocument
  ): string {

    if (
      document.amount === null
    ) {
      return '—';
    }

    const amount =
      new Intl.NumberFormat(
        'ru-RU',
        {
          maximumFractionDigits: 2
        }
      ).format(
        document.amount
      );

    return document.currency
      ? `${amount} ${document.currency}`
      : amount;
  }
}
