import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, describe, expect, it } from 'vitest';
import { AuthService, LoginResponse } from './auth.service';

describe('Login session', () => {
  afterEach(() => {
    localStorage.clear();
    sessionStorage.clear();
    TestBed.inject(HttpTestingController).verify();
  });

  it('keeps a non-remembered login in session storage only', () => {
    localStorage.setItem('docflow_access_token', 'previous-token');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const auth = TestBed.inject(AuthService);
    const http = TestBed.inject(HttpTestingController);
    const response: LoginResponse = {
      userId: 9,
      login: 'operator',
      fullName: 'Анна Петрова',
      email: null,
      role: 'DOCUMENT_OPERATOR',
      accessToken: 'new-token',
      tokenType: 'Bearer'
    };

    auth.login('operator', 'password', false).subscribe();
    const request = http.expectOne('http://localhost:8080/api/auth/login');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ login: 'operator', password: 'password' });
    request.flush(response);

    expect(sessionStorage.getItem('docflow_access_token')).toBe('new-token');
    expect(auth.getCurrentUser()?.userId).toBe(9);
    expect(localStorage.getItem('docflow_access_token')).toBeNull();
  });
});
