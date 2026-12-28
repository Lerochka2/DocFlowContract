import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';

export type ObligationKind = 'PAYMENT' | 'DELIVERY' | 'VALIDITY';
export type ObligationStatus = 'PROPOSED' | 'CONFIRMED' | 'REJECTED' | 'SUPERSEDED';

export interface ContractObligation {
  id: number;
  contractDocumentId: number;
  sourceDocumentId: number;
  kind: ObligationKind;
  dueDate: string | null;
  pageNumber: number;
  excerpt: string;
  status: ObligationStatus;
  currentFile: boolean;
  supersedesId: number | null;
  reviewedAt: string | null;
  completedAt: string | null;
}

/** обращается к серверным предложениям и задачам по срокам договора. */
@Injectable({ providedIn: 'root' })
export class ContractObligationService {
  private readonly base = 'http://localhost:8080/api/documents';
  constructor(private readonly http: HttpClient) { }

  list(documentId: number): Observable<ContractObligation[]> {
    return this.http.get<ContractObligation[]>(`${this.base}/${documentId}/obligations`);
  }

  confirm(documentId: number, id: number,
          request: { dueDate: string; supersedesId: number | null }): Observable<ContractObligation> {
    return this.http.post<ContractObligation>(
      `${this.base}/${documentId}/obligations/${id}/confirm`, request);
  }

  reject(documentId: number, id: number): Observable<ContractObligation> {
    return this.http.post<ContractObligation>(
      `${this.base}/${documentId}/obligations/${id}/reject`, {});
  }

  complete(documentId: number, id: number): Observable<ContractObligation> {
    return this.http.post<ContractObligation>(
      `${this.base}/${documentId}/obligations/${id}/complete`, {});
  }
}
