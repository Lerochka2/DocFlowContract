import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
/** описывает доступный отдел и его должности. */
export interface AccessDepartmentOption {
  department: string;
  positions: { name: string; roleCode: string }[];
}
/** описывает сохранённый запрос на доступ. */
export interface AccessRequestRecord {
  id:number; fullName:string; email:string; department:string; position:string; comment:string;
  status:'NEW'|'APPROVED'|'REJECTED'; createdAt:string; processedAt:string|null;
  adminComment:string|null; createdUserId:number|null;
}
/** отправляет запросы на доступ и получает варианты отделов и ролей. */
@Injectable({providedIn:'root'})
export class AccessRequestsService {
  private http=inject(HttpClient);
  private base='http://localhost:8080/api';
  readonly pendingCount=signal(0);
  /** отправляет запрос на доступ с выбранными отделом и должностью. */
  submit(data:Record<string,string>) { return this.http.post<{requestId:number}>(`${this.base}/public/access-requests`,data); }
  options() { return this.http.get<AccessDepartmentOption[]>(`${this.base}/public/access-requests/options`); }
  support() { return this.http.get<{email:string}>(`${this.base}/public/support`); }
  list() { return this.http.get<AccessRequestRecord[]>(`${this.base}/admin/access-requests`); }
  refreshCount() { this.http.get<{count:number}>(`${this.base}/admin/access-requests/count`).subscribe({next:r=>this.pendingCount.set(r.count),error:()=>this.pendingCount.set(0)}); }
  /** передаёт решение администратора об одобрении заявки. */
  approve(id:number,login:string,roleCode:string) { return this.http.post<AccessRequestRecord>(`${this.base}/admin/access-requests/${id}/approve`,{login,roleCode}); }
  reject(id:number,reason:string) { return this.http.post<AccessRequestRecord>(`${this.base}/admin/access-requests/${id}/reject`,{reason}); }
}
