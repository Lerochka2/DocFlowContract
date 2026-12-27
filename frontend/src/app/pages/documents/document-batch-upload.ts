import { Observable, catchError, concatMap, from, map, of, switchMap } from 'rxjs';

export type BatchUploadStatus =
  | 'ready'
  | 'review'
  | 'duplicate'
  | 'analysis_failed'
  | 'upload_failed'
  | 'invalid';

/** показывает итог отдельного PDF в пакетной загрузке. */
export interface BatchUploadResult {
  name: string;
  status: BatchUploadStatus;
  documentId: number | null;
  message: string;
}

interface BatchUploadGateway {
  uploadDocument(file: File): Observable<{ documentId: number; duplicateDetected: boolean }>;
  analyzeDocument(documentId: number): Observable<{ reviewRequired: boolean | null }>;
}

/** последовательно обрабатывает PDF, не прерывая пакет из-за одного сбоя. */
export function processDocumentBatch(
  files: File[], gateway: BatchUploadGateway
): Observable<BatchUploadResult> {
  return from(files).pipe(concatMap(file => {
    if (!file.name.toLowerCase().endsWith('.pdf')) {
      return of({ name: file.name, status: 'invalid', documentId: null,
        message: 'Разрешены только PDF-файлы.' } as BatchUploadResult);
    }
    if (!file.size || file.size > 20 * 1024 * 1024) {
      return of({ name: file.name, status: 'invalid', documentId: null,
        message: 'PDF должен быть не пустым и не больше 20 МБ.' } as BatchUploadResult);
    }
    return gateway.uploadDocument(file).pipe(
      switchMap(upload => {
        if (upload.duplicateDetected) {
          return of({ name: file.name, status: 'duplicate', documentId: upload.documentId,
            message: 'Уже есть в DocFlow.' } as BatchUploadResult);
        }
        return gateway.analyzeDocument(upload.documentId).pipe(
          map(analysis => ({
            name: file.name,
            status: analysis.reviewRequired === false ? 'ready' : 'review',
            documentId: upload.documentId,
            message: analysis.reviewRequired === false
              ? 'Анализ завершён; следующий шаг запущен автоматически.'
              : 'Анализ завершён; нужна ручная проверка.'
          } as BatchUploadResult)),
          catchError(() => of({ name: file.name, status: 'analysis_failed',
            documentId: upload.documentId,
            message: 'PDF сохранён, но AI-анализ не завершился. Откройте документ для повтора.'
          } as BatchUploadResult))
        );
      }),
      catchError(() => of({ name: file.name, status: 'upload_failed', documentId: null,
        message: 'Не удалось загрузить PDF.' } as BatchUploadResult))
    );
  }));
}
