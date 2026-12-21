import {
  HttpClient
} from '@angular/common/http';

import {
  Injectable
} from '@angular/core';

import {
  Observable
} from 'rxjs';


/** описывает сохранённую версию документа. */
export interface DocumentVersion {
  versionId: number;
  documentId: number;
  fileId: number;
  versionNumber: number;

  fileName: string;
  mimeType: string | null;
  sizeBytes: number | null;
  sha256Checksum: string | null;

  createdByUserId: number | null;
  createdByFullName: string | null;

  changeNote: string | null;
  createdAt: string | null;

  currentVersion: boolean;
}

/** описывает отличие текста, распознанное на страницах двух редакций. */
export interface VersionTextChange {
  kind: 'ADDED' | 'REMOVED' | 'MODIFIED';
  oldText: string | null;
  newText: string | null;
  oldPage: number | null;
  newPage: number | null;
}

export interface VersionMetadataChange {
  field: 'documentNumber' | 'documentDate' | 'amount' | 'currency'
    | 'subject' | 'validFrom' | 'validTo';
  label: string;
  oldValue: string | null;
  newValue: string;
}

export interface VersionComparison {
  oldVersionId: number;
  newVersionId: number;
  oldOcrUsed: boolean;
  newOcrUsed: boolean;
  changes: VersionTextChange[];
  metadataChanges: VersionMetadataChange[];
  oldRisk: { level: string; score: number; findingsCount: number } | null;
  newRisk: { level: string; score: number; findingsCount: number } | null;
}

/** результат проверки нового PDF перед повторной отправкой. */
export interface CorrectionPreview {
  fileId: number;
  predictedType: string | null;
  confidence: number | null;
  reviewRequired: boolean;
  ocrUsed: boolean;
  requiresOcr: boolean;
  metadataSuggestions: VersionMetadataChange[];
}


/** загружает новые версии документа и получает их историю. */
@Injectable({
  providedIn: 'root'
})
export class DocumentVersionService {

  private readonly apiUrl =
    'http://localhost:8080/api/documents';


  constructor(
    private readonly http: HttpClient
  ) {
  }


  getVersions(
    documentId: number
  ): Observable<DocumentVersion[]> {

    return this.http.get<DocumentVersion[]>(
      `${this.apiUrl}/${documentId}/versions`
    );
  }


  /** загружает новую PDF-версию существующего документа. */
  uploadVersion(
    documentId: number,
    file: File,
    changeNote: string | null
  ): Observable<DocumentVersion> {

    const formData =
      new FormData();

    formData.append(
      'file',
      file
    );

    if (changeNote) {
      formData.append(
        'changeNote',
        changeNote
      );
    }

    return this.http.post<DocumentVersion>(
      `${this.apiUrl}/${documentId}/versions`,
      formData
    );
  }


  getVersionFile(
    documentId: number,
    versionId: number
  ): Observable<Blob> {

    return this.http.get(
      `${this.apiUrl}/${documentId}/versions/${versionId}/file`,
      {
        responseType: 'blob'
      }
    );
  }

  compareVersions(documentId: number, oldVersionId: number,
                  newVersionId: number): Observable<VersionComparison> {
    return this.http.get<VersionComparison>(
      `${this.apiUrl}/${documentId}/versions/compare`,
      { params: { oldVersionId, newVersionId } }
    );
  }

  previewCurrentVersion(documentId: number): Observable<CorrectionPreview> {
    return this.http.get<CorrectionPreview>(
      `${this.apiUrl}/${documentId}/versions/current-preview`
    );
  }
}
