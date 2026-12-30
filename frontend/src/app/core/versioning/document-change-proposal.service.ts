import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';

/** описывает правку конкретной страницы и результат её рассмотрения. */
export interface DocumentChangeProposal {
  id: number;
  documentId: number;
  versionId: number;
  versionNumber: number;
  pageNumber: number;
  originalText: string;
  proposedText: string;
  reason: string;
  status: 'PENDING' | 'ACCEPTED' | 'REJECTED';
  authorUserId: number;
  authorFullName: string;
  createdAt: string;
  reviewerUserId: number | null;
  reviewerFullName: string | null;
  reviewComment: string | null;
  reviewedAt: string | null;
}

export interface CreateChangeProposal {
  versionId: number;
  pageNumber: number;
  originalText: string;
  proposedText: string;
  reason: string;
}

/** отправляет и получает правки PDF с проверкой доступа на сервере. */
@Injectable({ providedIn: 'root' })
export class DocumentChangeProposalService {
  private readonly base = 'http://localhost:8080/api/documents';

  constructor(private readonly http: HttpClient) { }

  list(documentId: number): Observable<DocumentChangeProposal[]> {
    return this.http.get<DocumentChangeProposal[]>(`${this.base}/${documentId}/change-proposals`);
  }

  create(documentId: number, request: CreateChangeProposal): Observable<DocumentChangeProposal> {
    return this.http.post<DocumentChangeProposal>(`${this.base}/${documentId}/change-proposals`, request);
  }

  decide(documentId: number, proposalId: number,
         request: { decision: 'ACCEPTED' | 'REJECTED'; comment: string | null }): Observable<DocumentChangeProposal> {
    return this.http.post<DocumentChangeProposal>(
      `${this.base}/${documentId}/change-proposals/${proposalId}/decision`, request);
  }
}
