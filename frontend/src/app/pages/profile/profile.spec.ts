import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { of } from 'rxjs';
import { vi, describe, it, expect, beforeEach, afterEach } from 'vitest';
import { ProfileWorkspace } from './profile';
import { AuthService } from '../../core/auth/auth.service';
import { ProfileDetails, UserReminder, ProfileService } from '../../core/profile/profile.service';

const user = { userId: 1, login: 'admin', fullName: 'Александрова Валерия',
  email: 'admin@company.by', role: 'ADMIN' };
const emptyDetails: ProfileDetails = { phone: '', position: '', department: '',
  contactEmail: '', photoDataUrl: '' };

describe('Profile workspace', () => {
  let fixture: any;
  let details: ProfileDetails;
  let reminders: UserReminder[];
  let api: any;
  let auth: any;

  async function openProfile() {
    fixture = TestBed.createComponent(ProfileWorkspace);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.componentInstance as ProfileWorkspace;
  }

  beforeEach(async () => {
    localStorage.clear();
    details = { ...emptyDetails };
    reminders = [{ id: 4, text: 'Проверить договор', createdAt: '2026-10-03T10:00:00',
      dueDate: null, assignee: null, completed: false }];
    auth = { getCurrentUser: () => user, me: () => of(user), updateCachedUser: vi.fn(),
      requestPasswordChangeCode: vi.fn(() => of({ maskedEmail: 'a***@company.by',
        expiresInSeconds: 300, resendAvailableInSeconds: 60 })) };
    api = {
      updateFullName: vi.fn((fullName: string) => of({ ...user, fullName })),
      getDetails: vi.fn(() => of({ ...details })),
      saveDetails: vi.fn((value: ProfileDetails) => {
        details = { ...value }; return of({ ...details });
      }),
      getReminders: vi.fn(() => of(reminders.map((r) => ({ ...r })))),
      createReminder: vi.fn((input: any) => {
        const value = { id: 5, ...input, completed: false, createdAt: '2026-10-03T10:00:00' };
        reminders = [value, ...reminders]; return of(value);
      }),
      updateReminder: vi.fn((id: number, input: any) => {
        const value = { ...reminders.find((r) => r.id === id)!, ...input };
        reminders = reminders.map((r) => r.id === id ? value : r);
        return of(value);
      }),
      deleteReminder: vi.fn(() => of(undefined)),
    };
    await TestBed.configureTestingModule({ imports: [ProfileWorkspace], providers: [
      { provide: AuthService, useValue: auth }, { provide: ProfileService, useValue: api },
      { provide: Router, useValue: { navigate: vi.fn() } },
    ] }).compileComponents();
  });

  afterEach(() => { fixture?.destroy(); localStorage.clear(); vi.restoreAllMocks(); });

  it('loads saved details again in a second session', async () => {
    const first = await openProfile();
    first.localProfile.phone = '+375 29 1234567';
    first.saveProfileDetails();
    expect(api.saveDetails).toHaveBeenCalledWith(expect.objectContaining({ phone: '+375 29 1234567' }));
    fixture.destroy();
    const second = await openProfile();
    expect(second.localProfile.phone).toBe('+375 29 1234567');
    expect(localStorage.getItem('docflow.profile.1')).toBeNull();
  });

  it('migrates legacy fields and completion once without replacing server data', async () => {
    details.position = 'Юрист';
    localStorage.setItem('docflow.profile.1', JSON.stringify({ position: 'Старое',
      department: 'Договорной отдел', completedReminders: [4] }));
    const first = await openProfile();
    expect(first.localProfile.position).toBe('Юрист');
    expect(first.localProfile.department).toBe('Договорной отдел');
    expect(first.isReminderCompleted(4)).toBe(true);
    expect(api.updateReminder).toHaveBeenCalledWith(4, expect.objectContaining({ completed: true }));
    fixture.destroy();
    await openProfile();
    expect(api.saveDetails).toHaveBeenCalledTimes(1);
    expect(api.updateReminder).toHaveBeenCalledTimes(1);
  });

  it('persists due date, assignee and completion through the API', async () => {
    const component = await openProfile();
    component.reminderText = 'Новая задача';
    component.reminderDueDate = '2027-01-03';
    component.reminderAssignee = 'Иванов';
    component.addReminder();
    expect(api.createReminder).toHaveBeenCalledWith({ text: 'Новая задача',
      dueDate: '2027-01-03', assignee: 'Иванов' });
    component.toggleReminder(5);
    expect(api.updateReminder).toHaveBeenCalledWith(5, { completed: true,
      dueDate: '2027-01-03', assignee: 'Иванов' });
    fixture.destroy();
    const second = await openProfile();
    expect(second.isReminderCompleted(5)).toBe(true);
  });

  it('rejects unsupported photo types and announces saved photo', async () => {
    const component = await openProfile();
    component.selectPhoto({ target: { files: [new File(['x'], 'bad.svg',
      { type: 'image/svg+xml' })], value: 'bad' } } as unknown as Event);
    expect(component.photoError).toBeTruthy();
    const changed = vi.fn();
    window.addEventListener('docflow-profile-photo-updated', changed);
    try {
      component.selectPhoto({ target: { files: [new File(['photo'], 'avatar.png',
        { type: 'image/png' })], value: 'avatar.png' } } as unknown as Event);
      await vi.waitFor(() => expect(changed).toHaveBeenCalledOnce());
      expect(details.photoDataUrl).toMatch(/^data:image\/png;base64,/);
      component.removePhoto();
      expect(details.photoDataUrl).toBe('');
    } finally { window.removeEventListener('docflow-profile-photo-updated', changed); }
  });
});
