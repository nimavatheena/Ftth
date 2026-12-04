import { Injectable } from '@angular/core';
import { StoredSession } from './auth.models';

export const SESSION_KEY = 'ftth.session';

/**
 * "Remember me" -> localStorage (shared by tabs, survives restarts);
 * otherwise sessionStorage (this tab only). Always re-reads storage so a token
 * rotated by another tab is picked up.
 */
@Injectable({ providedIn: 'root' })
export class TokenStorage {
  read(): StoredSession | null {
    return this.parse(this.get(localStorage)) ?? this.parse(this.get(sessionStorage));
  }

  write(session: StoredSession): void {
    const [target, other] = session.remember
      ? [localStorage, sessionStorage]
      : [sessionStorage, localStorage];
    try {
      target.setItem(SESSION_KEY, JSON.stringify(session));
      other.removeItem(SESSION_KEY);
    } catch {
      // Storage disabled or full (private mode): the session then lives only in memory.
    }
  }

  clear(): void {
    for (const s of [localStorage, sessionStorage]) {
      try {
        s.removeItem(SESSION_KEY);
      } catch {
        /* ignore */
      }
    }
  }

  private get(storage: Storage): string | null {
    try {
      return storage.getItem(SESSION_KEY);
    } catch {
      return null;
    }
  }

  private parse(raw: string | null): StoredSession | null {
    if (!raw) return null;
    try {
      const s = JSON.parse(raw) as StoredSession;
      return s?.refreshToken && s?.user ? s : null;
    } catch {
      return null;
    }
  }
}
