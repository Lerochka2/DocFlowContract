import { inject as injectPreferences } from '@angular/core';
import { UiPreferencesService } from '../../../core/settings/ui-preferences.service';
import {
  ChangeDetectorRef,
  Component,
  EventEmitter,
  Input,
  OnChanges,
  OnInit,
  Output,
  SimpleChanges
} from '@angular/core';

import {
  HttpErrorResponse
} from '@angular/common/http';

import {
  finalize
} from 'rxjs';

import {
  AiRiskAnalysis,
  AiRiskFinding,
  WorkspaceService
} from '../../../core/workspace/workspace.service';

/** показывает найденные риски договора и запускает их анализ. */
@Component({
  selector: 'app-contract-risk-analysis',
  standalone: true,
  templateUrl: './contract-risk-analysis.html',
  styleUrl: './contract-risk-analysis.scss'
})
export class ContractRiskAnalysisComponent implements OnInit, OnChanges {
  readonly uiPreferences = injectPreferences(UiPreferencesService);

  @Input({ required: true })
  documentId!: number;

  @Input()
  canAnalyze = false;

  @Input()
  currentFileId: number | null = null;

  @Output()
  pageRequested = new EventEmitter<number>();

  loading = false;

  loadingPrevious = false;

  result: AiRiskAnalysis | null = null;

  errorMessage = '';

  private requestGeneration = 0;

  constructor(
    private readonly workspaceService: WorkspaceService,
    private readonly changeDetectorRef: ChangeDetectorRef
  ) {
  }

  get displayedRisks(): AiRiskFinding[] {
    const risks = this.result?.risks ?? [];
    if (!this.uiPreferences.preferences().sortRisks) return risks;
    const order: Record<string, number> = { CRITICAL: 5, VERY_HIGH: 4, HIGH: 3, MEDIUM: 2, LOW: 1 };
    return [...risks].sort((a, b) => (order[b.severity] ?? 0) - (order[a.severity] ?? 0));
  }
  /** передаёт номер страницы найденного условия в просмотрщик документа. */
  openRiskPage(pageNumber: number | null): void {
    if (pageNumber && Number.isInteger(pageNumber) && pageNumber > 0
        && this.result?.sourceFileId != null
        && this.result.sourceFileId === this.currentFileId) {
      this.pageRequested.emit(pageNumber);
    }
  }
  isHighRisk(risk: AiRiskFinding): boolean {
    return this.uiPreferences.preferences().highlightHighRisks && ['CRITICAL', 'VERY_HIGH', 'HIGH'].includes(risk.severity);
  }
  ngOnInit(): void {
    this.loadLatest();
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['currentFileId'] && !changes['currentFileId'].firstChange) {
      this.invalidateForNewVersion();
      this.loadLatest();
    }
  }

  /** сбрасывает старые ссылки на страницы после замены PDF. */
  invalidateForNewVersion(): void {
    this.requestGeneration++;
    this.result = null;
    this.loadingPrevious = false;
    this.errorMessage = '';
    this.changeDetectorRef.markForCheck();
  }

  loadLatest(): void {

    if (
      !this.documentId
      ||
      this.loadingPrevious
    ) {
      return;
    }

    this.loadingPrevious = true;
    this.errorMessage = '';
    const generation = this.requestGeneration;

    this.workspaceService
      .getLatestContractRiskAnalysis(
        this.documentId
      )
      .pipe(
        finalize(
          () => {

            if (generation !== this.requestGeneration) return;
            this.loadingPrevious = false;

            this.changeDetectorRef
              .markForCheck();
          }
        )
      )
      .subscribe({

        next: result => {
          if (generation !== this.requestGeneration) return;
          this.result = result;

          this.changeDetectorRef
            .markForCheck();
        },

        error: (
          error: HttpErrorResponse
        ) => {
          if (generation !== this.requestGeneration) return;
          this.errorMessage =
            this.getErrorMessage(
              error
            );

          this.changeDetectorRef
            .markForCheck();
        }
      });
  }

  /** запускает проверку рисков выбранного договора. */
  analyze(): void {

    if (
      !this.canAnalyze
      ||
      this.loading
    ) {
      return;
    }

    this.loading = true;
    this.errorMessage = '';
    const generation = this.requestGeneration;

    this.workspaceService
      .analyzeContractRisks(
        this.documentId
      )
      .pipe(
        finalize(
          () => {

            this.loading = false;

            this.changeDetectorRef
              .markForCheck();
          }
        )
      )
      .subscribe({

        next: result => {
          if (generation !== this.requestGeneration) return;
          this.result = result;

          this.changeDetectorRef
            .markForCheck();
        },

        error: (
          error: HttpErrorResponse
        ) => {
          if (generation !== this.requestGeneration) return;
          this.errorMessage =
            this.getErrorMessage(
              error
            );

          this.changeDetectorRef
            .markForCheck();
        }
      });
  }

  get riskLevelLabel(): string {

    switch (
      this.result?.riskLevel
    ) {

      case 'HIGH':
        return 'Высокий риск';

      case 'MEDIUM':
        return 'Средний риск';

      case 'LOW':
        return 'Низкий риск';

      default:
        return 'Не определён';
    }
  }

  get riskLevelClass(): string {

    switch (
      this.result?.riskLevel
    ) {

      case 'HIGH':
        return 'high';

      case 'MEDIUM':
        return 'medium';

      case 'LOW':
        return 'low';

      default:
        return 'neutral';
    }
  }

  getSeverityLabel(
    risk: AiRiskFinding
  ): string {

    switch (risk.severity) {

      case 'HIGH':
        return 'Высокая значимость';

      case 'MEDIUM':
        return 'Средняя значимость';

      case 'LOW':
        return 'Низкая значимость';

      default:
        return 'Значимость не определена';
    }
  }

  formatAnalyzedAt(
    value: string | null | undefined
  ): string {

    if (!value) {
      return '—';
    }

    const [
      datePart,
      timePart = ''
    ] = value.split('T');

    const [
      year,
      month,
      day
    ] = datePart.split('-');

    const [
      hour = '00',
      minute = '00'
    ] = timePart.split(':');

    if (
      !year
      ||
      !month
      ||
      !day
    ) {
      return value;
    }

    return `${day}.${month}.${year}, ${hour}:${minute}`;
  }

  private getErrorMessage(
    error: HttpErrorResponse
  ): string {

    if (error.status === 0) {
      return 'Не удалось подключиться к серверу DocFlow.';
    }

    if (error.status === 409) {
      return (
        this.extractBackendMessage(error)
        ?? 'Для договора отсутствует распознанный текст.'
      );
    }

    if (error.status === 400) {
      return (
        this.extractBackendMessage(error)
        ?? 'Договор нельзя проанализировать.'
      );
    }

    return (
      this.extractBackendMessage(error)
      ?? 'Не удалось выполнить AI-анализ рисков.'
    );
  }

  private extractBackendMessage(
    error: HttpErrorResponse
  ): string | null {

    if (
      typeof error.error === 'string'
      &&
      error.error.trim()
    ) {
      return error.error;
    }

    if (
      error.error
      &&
      typeof error.error === 'object'
    ) {

      const value =
        error.error as {
          message?: unknown;
          detail?: unknown;
        };

      if (
        typeof value.message === 'string'
      ) {
        return value.message;
      }

      if (
        typeof value.detail === 'string'
      ) {
        return value.detail;
      }
    }

    return null;
  }
}
