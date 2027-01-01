import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { CurrentUserResponse } from '../auth/auth.service';

export interface ProfileDetails {
  phone: string;
  position: string;
  department: string;
  contactEmail: string;
  photoDataUrl: string;
}

export interface UserReminder {
  id: number;
  text: string;
  createdAt: string;
  dueDate: string | null;
  assignee: string | null;
  completed: boolean;
}

export interface ReminderInput {
  text: string;
  dueDate: string | null;
  assignee: string | null;
}

export interface ReminderUpdate {
  dueDate: string | null;
  assignee: string | null;
  completed: boolean;
}

@Injectable({ providedIn: 'root' })
export class ProfileService {
  private readonly apiUrl = 'http://localhost:8080/api/profile';

  constructor(private readonly http: HttpClient) {}

  updateFullName(fullName: string): Observable<CurrentUserResponse> {
    return this.http.patch<CurrentUserResponse>(`${this.apiUrl}/full-name`, { fullName });
  }

  getDetails(): Observable<ProfileDetails> {
    return this.http.get<ProfileDetails>(`${this.apiUrl}/details`);
  }

  saveDetails(details: ProfileDetails): Observable<ProfileDetails> {
    return this.http.put<ProfileDetails>(`${this.apiUrl}/details`, details);
  }

  getReminders(): Observable<UserReminder[]> {
    return this.http.get<UserReminder[]>(`${this.apiUrl}/reminders`);
  }

  createReminder(input: ReminderInput): Observable<UserReminder> {
    return this.http.post<UserReminder>(`${this.apiUrl}/reminders`, input);
  }

  updateReminder(reminderId: number, input: ReminderUpdate): Observable<UserReminder> {
    return this.http.patch<UserReminder>(`${this.apiUrl}/reminders/${reminderId}`, input);
  }

  deleteReminder(reminderId: number): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/reminders/${reminderId}`);
  }
}
