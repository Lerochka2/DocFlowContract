import '@angular/compiler';
import { describe, expect, it, vi } from 'vitest';
import { Subject, of } from 'rxjs';
import { AppShell } from './app-shell';

describe('app shell notification refresh', () => {
  it('does not start a second unread request while one is pending', () => {
    const pending = new Subject<{ unreadCount: number }>();
    const getUnreadCount = vi.fn(() => pending.asObservable());
    const shell = Object.create(AppShell.prototype) as AppShell;
    Object.assign(shell, {
      notificationService: { getUnreadCount },
      changeDetectorRef: { markForCheck: vi.fn() },
      notificationsOpen: false,
      notificationsLoading: false
    });

    shell.refreshUnreadCount();
    shell.refreshUnreadCount();
    expect(getUnreadCount).toHaveBeenCalledTimes(1);
    pending.next({ unreadCount: 4 });
    pending.complete();
    expect(shell.notificationCount).toBe(4);
    shell.refreshUnreadCount();
    expect(getUnreadCount).toHaveBeenCalledTimes(2);
  });

  it('takes the current avatar from persisted profile details', () => {
    const shell = Object.create(AppShell.prototype) as AppShell;
    Object.assign(shell, {
      currentUser: { userId: 4 },
      profileService: { getDetails: () => of({ photoDataUrl: 'data:image/png;base64,AAAA' }) },
      changeDetectorRef: { markForCheck: vi.fn() }
    });
    shell.onProfilePhotoUpdated();
    expect(shell.profilePhoto).toBe('data:image/png;base64,AAAA');
  });
});
