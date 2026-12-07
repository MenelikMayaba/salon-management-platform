import { Injectable } from '@angular/core';
import { StoredAuthSession } from './auth.models';

@Injectable({ providedIn: 'root' })
export class AuthTokenStorageService {
  private readonly storageKey = 'sms.authSession';

  saveSession(session: StoredAuthSession): void {
    localStorage.setItem(this.storageKey, JSON.stringify(session));
  }

  readSession(): StoredAuthSession | null {
    const storedValue = localStorage.getItem(this.storageKey);
    if (!storedValue) {
      return null;
    }

    try {
      const session = JSON.parse(storedValue) as StoredAuthSession;
      if (!session.accessToken || !session.user) {
        return null;
      }
      return session;
    } catch {
      return null;
    }
  }

  clearSession(): void {
    localStorage.removeItem(this.storageKey);
  }
}
