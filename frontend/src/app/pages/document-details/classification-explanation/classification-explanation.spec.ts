import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { WorkspaceService } from '../../../core/workspace/workspace.service';
import {
  ClassificationExplanationComponent,
  parseClassificationExplanation
} from './classification-explanation';

const explanation = JSON.stringify({
  method: 'tfidf_logreg_margin',
  compared_with: 'CONTRACT',
  supporting: [{ term: 'изменили цену', contribution: 0.51,
    before: 'Стороны ', match: 'изменили цену', after: ' договора.',
    excerpt: 'Стороны изменили цену договора.' }],
  opposing: []
});

describe('Classification explanation', () => {
  it('shows why a noisy OCR result needs manual review', () => {
    const noisy = JSON.stringify({ ...JSON.parse(explanation),
      quality_warnings: ['Повторяющийся текст: возможно, ошибка OCR.'] });
    const getLatestAiResult = vi.fn(() => of({
      predictedType: 'CONTRACT', explanation: noisy,
      probabilities: '{"CONTRACT":0.99}'
    }));
    TestBed.configureTestingModule({
      imports: [ClassificationExplanationComponent],
      providers: [{ provide: WorkspaceService, useValue: { getLatestAiResult } }]
    });
    const fixture = TestBed.createComponent(ClassificationExplanationComponent);
    fixture.componentRef.setInput('documentId', 42);
    fixture.componentRef.setInput('resultId', 19);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Повторяющийся текст: возможно, ошибка OCR.');
    expect(fixture.nativeElement.textContent).toContain('Проверьте PDF вручную');
  });

  it('explains an unsupported form without claiming a model probability for OTHER', () => {
    const guard = JSON.stringify({ method: 'document_form_guard', form: 'Акт сдачи-приемки',
      matched_heading: 'Акт сдачи-приемки оказанных услуг', base_prediction: 'CONTRACT' });
    const getLatestAiResult = vi.fn(() => of({
      predictedType: 'OTHER', explanation: guard,
      probabilities: '{"CONTRACT":0.51,"APPENDIX":0.25,"AMENDMENT_CHANGE":0.14,"AMENDMENT_PROLONGATION":0.10}'
    }));
    TestBed.configureTestingModule({
      imports: [ClassificationExplanationComponent],
      providers: [{ provide: WorkspaceService, useValue: { getLatestAiResult } }]
    });
    const fixture = TestBed.createComponent(ClassificationExplanationComponent);
    fixture.componentRef.setInput('documentId', 42);
    fixture.componentRef.setInput('resultId', 19);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Акт сдачи-приемки оказанных услуг');
    expect(fixture.nativeElement.textContent).toContain('ручную проверку');
    expect(fixture.nativeElement.textContent).toContain('51%');
    expect(fixture.nativeElement.textContent).not.toContain('Модель выбрала «Неподдерживаемый тип»');
  });

  it('ignores invalid or unrelated explanation data', () => {
    expect(parseClassificationExplanation('{bad')).toBeNull();
    expect(parseClassificationExplanation(JSON.stringify({ method: 'other', supporting: [] }))).toBeNull();
  });

  it('renders actual matched document fragment and probabilities', () => {
    const getLatestAiResult = vi.fn(() => of({
      predictedType: 'AMENDMENT_CHANGE', explanation,
      probabilities: '{"AMENDMENT_CHANGE":0.65,"CONTRACT":0.35}'
    }));
    TestBed.configureTestingModule({
      imports: [ClassificationExplanationComponent],
      providers: [{ provide: WorkspaceService, useValue: { getLatestAiResult } }]
    });
    const fixture = TestBed.createComponent(ClassificationExplanationComponent);
    fixture.componentRef.setInput('documentId', 42);
    fixture.componentRef.setInput('resultId', 19);
    fixture.detectChanges();

    expect(getLatestAiResult).toHaveBeenCalledWith(42);
    expect(fixture.nativeElement.querySelector('mark')?.textContent).toBe('изменили цену');
    expect(fixture.nativeElement.querySelector('.feature-label')?.textContent).toContain('изменили цену');
    expect(fixture.nativeElement.textContent).toContain('65%');
    expect(fixture.nativeElement.textContent).toContain('Договор');
  });

  it('lets the reader expand a source fragment and explains what the comparison means', () => {
    const getLatestAiResult = vi.fn(() => of({
      predictedType: 'AMENDMENT_CHANGE', explanation,
      probabilities: '{"AMENDMENT_CHANGE":0.65,"CONTRACT":0.35}'
    }));
    TestBed.configureTestingModule({
      imports: [ClassificationExplanationComponent],
      providers: [{ provide: WorkspaceService, useValue: { getLatestAiResult } }]
    });
    const fixture = TestBed.createComponent(ClassificationExplanationComponent);
    fixture.componentRef.setInput('documentId', 42);
    fixture.componentRef.setInput('resultId', 19);
    fixture.detectChanges();

    const fragment = fixture.nativeElement.querySelector('details.evidence-row') as HTMLDetailsElement;
    expect(fragment).toBeTruthy();
    expect(fragment.open).toBe(false);
    expect(fragment.querySelector('summary')?.textContent).toContain('изменили цену');
    fragment.querySelector('summary')?.click();
    fixture.detectChanges();
    expect(fragment.open).toBe(true);
    expect(fragment.querySelector('mark')?.textContent).toBe('изменили цену');
    const help = fixture.nativeElement.querySelector('details.explanation-help') as HTMLDetailsElement;
    expect(help.open).toBe(false);
    help.querySelector('summary')?.click();
    expect(help.open).toBe(true);
    expect(help.textContent).toContain('относительную силу');
    expect(help.textContent).toContain('другие типы документов');
  });

  it('offers a retry when explanation loading fails', () => {
    const getLatestAiResult = vi.fn()
      .mockReturnValueOnce(throwError(() => new Error('offline')))
      .mockReturnValueOnce(of({ predictedType: 'AMENDMENT_CHANGE', explanation, probabilities: '{}' }));
    TestBed.configureTestingModule({
      imports: [ClassificationExplanationComponent],
      providers: [{ provide: WorkspaceService, useValue: { getLatestAiResult } }]
    });
    const fixture = TestBed.createComponent(ClassificationExplanationComponent);
    fixture.componentRef.setInput('documentId', 42);
    fixture.componentRef.setInput('resultId', 19);
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Не удалось загрузить');
    const retry = fixture.nativeElement.querySelector('button.retry-explanation') as HTMLButtonElement;
    expect(retry).toBeTruthy();
    retry.click();
    fixture.detectChanges();
    expect(getLatestAiResult).toHaveBeenCalledTimes(2);
    expect(fixture.nativeElement.querySelector('details.evidence-row')).toBeTruthy();
  });
});
