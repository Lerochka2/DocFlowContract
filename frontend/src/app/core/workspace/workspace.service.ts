import {
  HttpClient,
  HttpParams
} from '@angular/common/http';

import {
  Injectable
} from '@angular/core';

import { EMPTY, Observable, expand, map, reduce } from 'rxjs';

export type DocumentTypeCode =
  | 'CONTRACT'
  | 'AMENDMENT_CHANGE'
  | 'AMENDMENT_PROLONGATION'
  | 'APPENDIX';

/** содержит показатели дашборда. */
export interface WorkspaceDashboard {
  totalDocuments: number;
  uploaded: number;
  aiProcessing: number;
  reviewRequired: number;
  linkRequired: number;
  linked: number;
  verified: number;
  readyForSed: number;
  sentToSed: number;
  processingFailed: number;
  sedError: number;
  expiringSoonContracts: number;
  expiredContracts: number;

  approvalCycles: number;
  approvalPending: number;
  approvalInProgress: number;
  approvalApproved: number;
  approvalReturned: number;
  approvalRejected: number;
  approvalOverdue: number;

  approvalCompletedOnTime: number;
  approvalCompletedLate: number;
  approvalSlaCompliancePercent: number;
  averageApprovalTimeHours: number;
  approvalReturnRatePercent: number;

  riskAnalyzedDocuments: number;
  lowRiskContracts: number;
  mediumRiskContracts: number;
  highRiskContracts: number;
  averageRiskScore: number;
}

/** содержит активность за день. */
export interface WorkspaceActivityDay {
  date: string;
  documentCount: number;
}

/** содержит активность за временной интервал. */
export interface WorkspaceActivityTimeSlot {
  date: string;
  startHour: number;
  documentCount: number;
}

/** содержит данные для графиков активности. */
export interface WorkspaceActivity {
  days: number;
  today: number;
  last7Days: number;
  last30Days: number;
  averagePerDay30: number;
  maxDailyDocuments: number;
  activity: WorkspaceActivityDay[];
  timeActivity: WorkspaceActivityTimeSlot[];
}

/** описывает документ в рабочем списке. */
export interface WorkspaceDocument {
  documentId: number;
  fileId: number | null;
  originalName: string | null;
  documentType: string | null;
  status: string | null;
  documentNumber: string | null;
  documentDate: string | null;
  subject: string | null;
  amount: number | null;
  currency: string | null;

  expirationStatus: string | null;
  daysUntilExpiration: number | null;

  createdAt: string | null;
  updatedAt: string | null;
  matchPageNumber?: number | null;
  matchExcerpt?: string | null;
}

export interface WorkspaceDocumentPage {
  items: WorkspaceDocument[];
  total: number;
  page: number;
  size: number;
}

export interface DocumentSavedView {
  id: number;
  name: string;
  query: string | null;
  type: string | null;
  status: string | null;
  expirationStatus: string | null;
}

export type DocumentSavedViewRequest = Omit<DocumentSavedView, 'id'>;

/** сохраняемый сервером итог файла внутри пакета. */
export interface WorkspaceDocumentBatchItem {
  id: number;
  name: string;
  documentId: number | null;
  status: 'QUEUED' | 'PROCESSING' | 'RETRY_WAIT' | 'READY' | 'REVIEW' | 'DUPLICATE' | 'INVALID' | 'FAILED';
  attempts: number;
  message: string | null;
}

/** пакет остаётся доступным после повторного входа в систему. */
export interface WorkspaceDocumentBatch {
  id: number;
  createdAt: string;
  completed: number;
  total: number;
  items: WorkspaceDocumentBatchItem[];
}

/** личный шаблон разделов и области PDF-отчёта. */
export interface WorkspaceReportTemplate {
  name: string;
  sections: string[];
  filters?: { type: string; status: string; expirationStatus: string };
  activityDays?: 30 | 90 | 365;
}

/** содержит краткий итог AI-анализа документа. */
export interface DocumentAiSummary {
  resultId: number;
  predictedType: string | null;
  confidence: number | null;
  processingStatus: string | null;
}

/** содержит краткий итог маршрутизации. */
export interface DocumentRoutingSummary {
  routeId: number;
  routingTarget: string | null;
  routingStatus: string | null;
  routingReason: string | null;
  routedAt: string | null;
}

/** содержит сведения о связи с договором. */
export interface DocumentLinkSummary {
  linkId: number;
  contractDocumentId: number;
  contractDocumentNumber: string | null;
  contractDocumentDate: string | null;
  linkedAt: string | null;
}

/** содержит краткий итог передачи в СЭД. */
export interface DocumentSedSummary {
  dispatchId: number;
  dispatchStatus: string | null;
  externalDocumentId: string | null;
  responseMessage: string | null;
  sentAt: string | null;
}

export type DocumentDecisionCode =
  | 'APPROVE'
  | 'RETURN_FOR_CORRECTION'
  | 'REJECT';

/** описывает отправляемое решение по документу. */
export interface DocumentDecisionRequest {
  decision: DocumentDecisionCode;
  comment: string | null;
}

/** описывает полученное решение по документу. */
export interface DocumentDecisionResponse {
  id: number;
  documentId: number;
  decision: DocumentDecisionCode;
  documentStatus: string;
  comment: string | null;
  userId: number;
  userFullName: string;
  createdAt: string | null;
}
/** содержит новый комментарий к документу. */
export interface DocumentCommentRequest {
  comment: string;
  parentCommentId: number | null;
  pageNumber: number | null;
}

/** описывает сохранённый комментарий. */
export interface DocumentCommentResponse {
  id: number;
  documentId: number;
  userId: number;
  userFullName: string;
  comment: string;
  createdAt: string;
  parentCommentId: number | null;
  pageNumber: number | null;
}

export type AuditActorType =
  | 'USER'
  | 'SYSTEM';

/** описывает событие истории документа. */
export interface DocumentAuditEventResponse {
  id: number;
  documentId: number;
  eventType: string;
  actorType: AuditActorType;
  userId: number | null;
  actorName: string;
  description: string;
  details: string | null;
  createdAt: string;
}
/** описывает один найденный риск договора. */
export interface AiRiskFinding {
  code: string;
  title: string;
  severity: string;
  weight: number;
  evidence: string;
  pageNumber: number | null;
  explanation: string;
  recommendation: string;
}

/** содержит результат анализа рисков договора. */
export interface AiRiskAnalysis {
  analysisId: number;
  sourceFileId: number | null;
  riskLevel: string;
  riskScore: number;
  riskCount: number;
  risks: AiRiskFinding[];
  summary: string;
  analyzerVersion: string;
  analyzedAt: string;
}

/** содержит общую сводку по документу. */
export interface DocumentSummary {
  documentId: number;
  fileId: number | null;
  originalName: string | null;
  documentType: string | null;
  status: string | null;

  documentNumber: string | null;
  documentDate: string | null;
  amount: number | null;
  currency: string | null;
  subject: string | null;
  validFrom: string | null;
  validTo: string | null;

  expirationStatus: string | null;
  daysUntilExpiration: number | null;

  ai: DocumentAiSummary | null;
  routing: DocumentRoutingSummary | null;
  link: DocumentLinkSummary | null;
  sed: DocumentSedSummary | null;

  linkedDocumentsCount: number;
}

/** содержит текущие реквизиты документа. */
export interface DocumentMetadata {
  documentId: number;
  documentType: string | null;
  status: string | null;
  documentNumber: string | null;
  documentDate: string | null;
  amount: number | null;
  currency: string | null;
  subject: string | null;
  validFrom: string | null;
  validTo: string | null;
  referencedContractNumber: string | null;
  referencedContractDate: string | null;
}

/** содержит исправленные реквизиты для сохранения. */
export interface DocumentMetadataRequest {
  documentNumber: string | null;
  documentDate: string | null;
  amount: number | null;
  currency: string | null;
  subject: string | null;
  validFrom: string | null;
  validTo: string | null;
  referencedContractNumber: string | null;
  referencedContractDate: string | null;
}

/** описывает договор, доступный для привязки. */
export interface ContractCandidate {
  contractDocumentId: number;
  documentNumber: string | null;
  documentDate: string | null;
  subject: string | null;
  status: string | null;
}

/** содержит данные для связи с договором. */
export interface DocumentLinkRequest {
  contractDocumentId: number;
}

/** описывает сохранённую связь с договором. */
export interface DocumentLinkResponse {
  linkId: number;
  childDocumentId: number;
  childDocumentType: string;
  contractDocumentId: number;
  contractDocumentType: string;
  childDocumentStatus: string;
  routingTarget: string;
  routingStatus: string;
  linkedAt: string;
}

export type DocumentComparisonStatus =
  | 'SAME'
  | 'CHANGED'
  | 'NOT_SPECIFIED';


/** содержит результат сравнения одного реквизита. */
export interface DocumentFieldComparison {
  field: string;
  label: string;
  contractValue: string | null;
  additionalValue: string | null;
  status: DocumentComparisonStatus;
}


/** содержит итог сравнения двух документов. */
export interface DocumentComparison {
  additionalDocumentId: number;
  additionalDocumentType: string;
  additionalDocumentNumber: string | null;
  additionalDocumentDate: string | null;

  contractDocumentId: number;
  contractDocumentNumber: string | null;
  contractDocumentDate: string | null;

  referencedContractMatches: boolean | null;

  changedFieldsCount: number;

  comparisons: DocumentFieldComparison[];
}

/** содержит решение ручной проверки. */
export interface ManualReviewRequest {
  documentType: DocumentTypeCode;
}

/** описывает результат ручной проверки. */
export interface ManualReviewResponse {
  documentId: number;
  documentType: string;
  documentStatus: string;
  routingTarget: string | null;
  routingStatus: string | null;
}

/** содержит результат подготовки к СЭД. */
export interface SedPreparationResponse {
  documentId: number;
  documentType: string;
  status: string;
  documentNumber: string | null;
  documentDate: string | null;
  subject: string | null;
  routingTarget: string;
}

/** содержит результат отправки в СЭД. */
export interface SedDispatchResponse {
  dispatchId: number;
  documentId: number;
  documentType: string | null;
  documentStatus: string | null;
  dispatchStatus: string;
  externalDocumentId: string | null;
  responseMessage: string | null;
  sentAt: string | null;
}

/** содержит результат загрузки PDF. */
export interface DocumentUploadResponse {
  documentId: number;
  fileId: number;
  originalName: string;
  status: string;
  duplicateDetected: boolean;
  sha256Checksum: string;
}

/** содержит результат запуска AI-обработки. */
export interface AiProcessingResponse {
  resultId: number;
  documentId: number;
  predictedType: string | null;
  documentType: string | null;
  confidence: number | null;
  classificationAccepted: boolean | null;
  reviewRequired: boolean | null;
  requiresOcr: boolean | null;
  modelVersion: string | null;
  processingStatus: string | null;
  probabilities: Record<string, number>;
  recognizedText: string | null;
}

/** содержит сохранённые вероятности и объяснение последнего анализа текущего PDF. */
export interface AiClassificationResult {
  predictedType: string | null;
  probabilities: string | null;
  explanation: string | null;
}

/** обменивается с сервером данными о документах, AI-анализе и рабочих разделах. */
@Injectable({
  providedIn: 'root'
})
export class WorkspaceService {

  private readonly workspaceApiUrl =
    'http://localhost:8080/api/workspace';

  private readonly documentsApiUrl =
    'http://localhost:8080/api/documents';

  private readonly documentBatchesApiUrl =
    'http://localhost:8080/api/document-batches';

  constructor(
    private readonly http: HttpClient
  ) {
  }

  getDashboard(type?: string, status?: string, expirationStatus?: string): Observable<WorkspaceDashboard> {

    let params = new HttpParams();
    if (type) params = params.set('type', type);
    if (status) params = params.set('status', status);
    if (expirationStatus) params = params.set('expirationStatus', expirationStatus);

    return this.http.get<WorkspaceDashboard>(
      `${this.workspaceApiUrl}/dashboard`, { params }
    );
  }

  /** загружает сохранённые на сервере шаблоны текущего пользователя. */
  getReportTemplates(): Observable<WorkspaceReportTemplate[]> {
    return this.http.get<WorkspaceReportTemplate[]>(`${this.workspaceApiUrl}/report-templates`);
  }

  /** сохраняет личный шаблон, доступный после входа с другого устройства. */
  saveReportTemplate(template: WorkspaceReportTemplate): Observable<WorkspaceReportTemplate> {
    return this.http.post<WorkspaceReportTemplate>(`${this.workspaceApiUrl}/report-templates`, template);
  }

  getActivity(
    days: 30 | 90 | 365 = 90,
    type?: string,
    status?: string,
    expirationStatus?: string
  ): Observable<WorkspaceActivity> {

    let params =
      new HttpParams()
        .set(
          'days',
          days.toString()
        );
    if (type) params = params.set('type', type);
    if (status) params = params.set('status', status);
    if (expirationStatus) params = params.set('expirationStatus', expirationStatus);

    return this.http.get<WorkspaceActivity>(
      `${this.workspaceApiUrl}/activity`,
      {
        params
      }
    );
  }


  /** Fetches one bounded result page, including the count of all matches. */
  getDocumentPage(
    query?: string,
    type?: string,
    status?: string,
    expirationStatus?: string,
    page = 0,
    size = 25
  ): Observable<WorkspaceDocumentPage> {

    let params =
      new HttpParams().set('page', page).set('size', size);

    if (query?.trim()) {

      params = params.set(
        'query',
        query.trim()
      );
    }

    if (type?.trim()) {

      params = params.set(
        'type',
        type.trim()
      );
    }

    if (status?.trim()) {

      params = params.set(
        'status',
        status.trim()
      );
    }

    if (expirationStatus?.trim()) {

      params = params.set(
        'expirationStatus',
        expirationStatus.trim()
      );
    }

    return this.http.get<WorkspaceDocumentPage>(
      `${this.workspaceApiUrl}/documents`,
      {
        params
      }
    );
  }

  /** Preserves existing whole-list consumers while the API returns bounded pages. */
  getDocuments(
    query?: string,
    type?: string,
    status?: string,
    expirationStatus?: string
  ): Observable<WorkspaceDocument[]> {
    return this.getDocumentPage(query, type, status, expirationStatus, 0, 100).pipe(
      expand(result => (result.page + 1) * result.size < result.total
        ? this.getDocumentPage(query, type, status, expirationStatus, result.page + 1, 100)
        : EMPTY),
      map(result => result.items),
      reduce((all, items) => all.concat(items), [] as WorkspaceDocument[])
    );
  }

  getDocumentSavedViews(): Observable<DocumentSavedView[]> {
    return this.http.get<DocumentSavedView[]>(`${this.workspaceApiUrl}/document-views`);
  }

  saveDocumentView(request: DocumentSavedViewRequest): Observable<DocumentSavedView> {
    return this.http.post<DocumentSavedView>(`${this.workspaceApiUrl}/document-views`, request);
  }

  deleteDocumentView(id: number): Observable<void> {
    return this.http.delete<void>(`${this.workspaceApiUrl}/document-views/${id}`);
  }

  getDocumentSummary(
    documentId: number
  ): Observable<DocumentSummary> {

    return this.http.get<DocumentSummary>(
      `${this.documentsApiUrl}/${documentId}/summary`
    );
  }

  getDocumentMetadata(
    documentId: number
  ): Observable<DocumentMetadata> {

    return this.http.get<DocumentMetadata>(
      `${this.documentsApiUrl}/${documentId}/metadata`
    );
  }

  updateDocumentMetadata(
    documentId: number,
    request: DocumentMetadataRequest
  ): Observable<DocumentMetadata> {

    return this.http.put<DocumentMetadata>(
      `${this.documentsApiUrl}/${documentId}/metadata`,
      request
    );
  }

  /** отправляет подтверждённый тип документа после ручной проверки. */
  reviewDocument(
    documentId: number,
    documentType: DocumentTypeCode
  ): Observable<ManualReviewResponse> {

    const request: ManualReviewRequest = {
      documentType
    };

    return this.http.post<ManualReviewResponse>(
      `${this.documentsApiUrl}/${documentId}/review`,
      request
    );
  }

  getLinkCandidates(
    documentId: number
  ): Observable<ContractCandidate[]> {

    return this.http.get<ContractCandidate[]>(
      `${this.documentsApiUrl}/${documentId}/link-candidates`
    );
  }

  /** сохраняет связь документа с договором. */
  linkDocument(
    documentId: number,
    contractDocumentId: number
  ): Observable<DocumentLinkResponse> {

    const request: DocumentLinkRequest = {
      contractDocumentId
    };

    return this.http.post<DocumentLinkResponse>(
      `${this.documentsApiUrl}/${documentId}/link`,
      request
    );
  }

  getDocumentComparison(
    documentId: number
  ): Observable<DocumentComparison> {

    return this.http.get<DocumentComparison>(
      `${this.documentsApiUrl}/${documentId}/comparison`
    );
  }

  /** передаёт решение пользователя по документу. */
  decideDocument(
    documentId: number,
    decision: DocumentDecisionCode,
    comment: string | null
  ): Observable<DocumentDecisionResponse> {

    const request: DocumentDecisionRequest = {
      decision,
      comment
    };

    return this.http.post<DocumentDecisionResponse>(
      `${this.documentsApiUrl}/${documentId}/decision`,
      request
    );
  }

  getDocumentDecisions(
    documentId: number
  ): Observable<DocumentDecisionResponse[]> {

    return this.http.get<DocumentDecisionResponse[]>(
      `${this.documentsApiUrl}/${documentId}/decisions`
    );
  }

  getDocumentComments(
    documentId: number
  ): Observable<DocumentCommentResponse[]> {

    return this.http.get<DocumentCommentResponse[]>(
      `${this.documentsApiUrl}/${documentId}/comments`
    );
  }

  getDocumentAudit(
    documentId: number
  ): Observable<DocumentAuditEventResponse[]> {

    return this.http.get<DocumentAuditEventResponse[]>(
      `${this.documentsApiUrl}/${documentId}/audit`
    );
  }

  addDocumentComment(
    documentId: number,
    comment: string,
    context: { parentCommentId?: number | null; pageNumber?: number | null } = {}
  ): Observable<DocumentCommentResponse> {

    const request: DocumentCommentRequest = {
      comment,
      parentCommentId: context.parentCommentId ?? null,
      pageNumber: context.pageNumber ?? null
    };

    return this.http.post<DocumentCommentResponse>(
      `${this.documentsApiUrl}/${documentId}/comments`,
      request
    );
  }
  resubmitDocumentForReview(
    documentId: number,
    confirmation: { fileId: number; documentType: DocumentTypeCode; metadataReviewed: true }
  ): Observable<string> {

    return this.http.post<string>(
      `${this.documentsApiUrl}/${documentId}/resubmit-for-review`,
      confirmation
    );
  }
  prepareDocumentForSed(
    documentId: number
  ): Observable<SedPreparationResponse> {

    return this.http.post<SedPreparationResponse>(
      `${this.documentsApiUrl}/${documentId}/prepare-for-sed`,
      null
    );
  }

  /** запускает передачу подготовленного документа в СЭД. */
  sendDocumentToSed(
    documentId: number
  ): Observable<SedDispatchResponse> {

    return this.http.post<SedDispatchResponse>(
      `${this.documentsApiUrl}/${documentId}/send-to-sed`,
      null
    );
  }

  getSedDispatchHistory(
    documentId: number
  ): Observable<SedDispatchResponse[]> {

    return this.http.get<SedDispatchResponse[]>(
      `${this.documentsApiUrl}/${documentId}/sed-dispatches`
    );
  }

  /** загружает PDF и возвращает идентификатор нового документа. */
  uploadDocument(
    file: File
  ): Observable<DocumentUploadResponse> {

    const formData =
      new FormData();

    formData.append(
      'file',
      file
    );

    return this.http.post<DocumentUploadResponse>(
      `${this.documentsApiUrl}/upload`,
      formData
    );
  }

  /** передаёт несколько PDF серверу для фоновой обработки. */
  createDocumentBatch(files: File[]): Observable<WorkspaceDocumentBatch> {
    const body = new FormData();
    for (const file of files) body.append('files', file);
    return this.http.post<WorkspaceDocumentBatch>(this.documentBatchesApiUrl, body);
  }

  getRecentDocumentBatches(): Observable<WorkspaceDocumentBatch[]> {
    return this.http.get<WorkspaceDocumentBatch[]>(this.documentBatchesApiUrl);
  }

  getDocumentBatch(id: number): Observable<WorkspaceDocumentBatch> {
    return this.http.get<WorkspaceDocumentBatch>(`${this.documentBatchesApiUrl}/${id}`);
  }

  retryDocumentBatchItem(batchId: number, itemId: number): Observable<WorkspaceDocumentBatch> {
    return this.http.post<WorkspaceDocumentBatch>(
      `${this.documentBatchesApiUrl}/${batchId}/items/${itemId}/retry`, null);
  }

  getLatestContractRiskAnalysis(
    documentId: number
  ): Observable<AiRiskAnalysis | null> {

    return this.http.get<AiRiskAnalysis | null>(
      `${this.documentsApiUrl}/${documentId}/risk-analysis`
    );
  }

  analyzeContractRisks(
    documentId: number
  ): Observable<AiRiskAnalysis> {

    return this.http.post<AiRiskAnalysis>(
      `${this.documentsApiUrl}/${documentId}/risk-analysis`,
      null
    );
  }

  /** запускает AI-анализ выбранного документа. */
  analyzeDocument(
    documentId: number
  ): Observable<AiProcessingResponse> {

    return this.http.post<AiProcessingResponse>(
      `${this.documentsApiUrl}/${documentId}/analyze`,
      null
    );
  }

  getLatestAiResult(documentId: number): Observable<AiClassificationResult> {
    return this.http.get<AiClassificationResult>(
      `${this.documentsApiUrl}/${documentId}/ai-results/latest`
    );
  }

  archiveDocument(
    documentId: number
  ): Observable<{
    documentId: number;
    status: string;
    updatedAt: string;
  }> {

    return this.http.post<{
      documentId: number;
      status: string;
      updatedAt: string;
    }>(
      `${this.documentsApiUrl}/${documentId}/archive`,
      null
    );
  }


  restoreDocument(
    documentId: number
  ): Observable<{
    documentId: number;
    status: string;
    updatedAt: string;
  }> {

    return this.http.post<{
      documentId: number;
      status: string;
      updatedAt: string;
    }>(
      `${this.documentsApiUrl}/${documentId}/restore`,
      null
    );
  }

  deleteDocument(
    documentId: number
  ): Observable<void> {

    return this.http.delete<void>(
      `${this.documentsApiUrl}/${documentId}`
    );
  }
}
