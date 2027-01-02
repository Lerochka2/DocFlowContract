import { Component, Input, OnChanges } from '@angular/core';
import { WorkspaceService } from '../../../core/workspace/workspace.service';

interface Evidence {
  term: string;
  contribution: number;
  before: string;
  match: string;
  after: string;
}

export interface ModelClassificationExplanation {
  method: 'tfidf_logreg_margin';
  compared_with: string;
  supporting: Evidence[];
  opposing: Evidence[];
  quality_warnings?: string[];
}

export interface FormGuardExplanation {
  method: 'document_form_guard';
  form: string;
  matched_heading: string;
  base_prediction: string;
  quality_warnings?: string[];
}

export type ClassificationExplanation = ModelClassificationExplanation | FormGuardExplanation;

const TYPE_LABELS: Record<string, string> = {
  CONTRACT: 'Договор',
  AMENDMENT_CHANGE: 'Соглашение об изменении',
  AMENDMENT_PROLONGATION: 'Соглашение о продлении',
  APPENDIX: 'Приложение',
  OTHER: 'Неподдерживаемый тип'
};

/** проверяет сохранённые признаки перед показом в карточке документа. */
export function parseClassificationExplanation(raw: string | null): ClassificationExplanation | null {
  if (!raw) return null;
  try {
    const value: unknown = JSON.parse(raw);
    if (typeof value !== 'object' || value === null) return null;
    const data = value as Record<string, unknown>;
    if (data['quality_warnings'] !== undefined &&
      (!Array.isArray(data['quality_warnings']) ||
        !data['quality_warnings'].every((warning: unknown) => typeof warning === 'string' && warning.length <= 200))) {
      return null;
    }
    if (data['method'] === 'document_form_guard') {
      if (typeof data['form'] !== 'string' || typeof data['matched_heading'] !== 'string'
        || typeof data['base_prediction'] !== 'string') return null;
      return data as unknown as FormGuardExplanation;
    }
    if (data['method'] !== 'tfidf_logreg_margin'
      || typeof data['compared_with'] !== 'string'
      || !Array.isArray(data['supporting'])
      || !Array.isArray(data['opposing'])) return null;
    const valid = (item: unknown): item is Evidence => {
      if (typeof item !== 'object' || item === null) return false;
      const row = item as Record<string, unknown>;
      return typeof row['term'] === 'string'
        && typeof row['contribution'] === 'number'
        && Number.isFinite(row['contribution'])
        && typeof row['before'] === 'string'
        && typeof row['match'] === 'string'
        && typeof row['after'] === 'string';
    };
    if (![...data['supporting'], ...data['opposing']].every(valid)) return null;
    return data as unknown as ClassificationExplanation;
  } catch {
    return null;
  }
}

/** показывает вероятности типов и фрагменты PDF, повлиявшие на прогноз модели. */
@Component({
  selector: 'app-classification-explanation',
  standalone: true,
  templateUrl: './classification-explanation.html',
  styleUrl: './classification-explanation.scss'
})
export class ClassificationExplanationComponent implements OnChanges {
  @Input() documentId = 0;
  @Input() resultId = 0;
  loading = false;
  unavailable = false;
  loadFailed = false;
  explanation: ClassificationExplanation | null = null;
  probabilities: { code: string; label: string; percent: number }[] = [];
  predictedType = '';
  private requestToken = 0;

  constructor(private readonly workspaceService: WorkspaceService) {}

  ngOnChanges(): void {
    this.loadExplanation();
  }

  loadExplanation(): void {
    const token = ++this.requestToken;
    this.loading = !!(this.documentId && this.resultId);
    this.unavailable = false;
    this.loadFailed = false;
    this.explanation = null;
    this.probabilities = [];
    this.predictedType = '';
    if (!this.loading) return;
    this.workspaceService.getLatestAiResult(this.documentId).subscribe({
      next: result => {
        if (token !== this.requestToken) return;
        this.explanation = parseClassificationExplanation(result.explanation);
        this.predictedType = result.predictedType ?? '';
        try {
          const parsed: unknown = JSON.parse(result.probabilities ?? '{}');
          if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
            this.probabilities = Object.entries(parsed).filter(([code, value]) =>
              Object.prototype.hasOwnProperty.call(TYPE_LABELS, code)
              && typeof value === 'number' && Number.isFinite(value)
              && value >= 0 && value <= 1
            ).map(([code, value]) => ({
              code, label: TYPE_LABELS[code], percent: Math.round((value as number) * 100)
            })).sort((a, b) => b.percent - a.percent);
          }
        } catch { this.probabilities = []; }
        this.loading = false;
        this.unavailable = !this.explanation;
      },
      error: () => {
        if (token !== this.requestToken) return;
        this.loading = false;
        this.loadFailed = true;
      }
    });
  }

  typeLabel(code: string): string { return TYPE_LABELS[code] ?? code; }

  contributionWidth(item: Evidence): number {
    const modelExplanation = this.explanation?.method === 'tfidf_logreg_margin'
      ? this.explanation : null;
    const values = [
      ...(modelExplanation?.supporting ?? []),
      ...(modelExplanation?.opposing ?? [])
    ].map(evidence => Math.abs(evidence.contribution));
    const maximum = Math.max(...values, 0);
    return maximum ? Math.max(8, Math.round(Math.abs(item.contribution) / maximum * 100)) : 0;
  }
}
