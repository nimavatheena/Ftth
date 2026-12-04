import { HttpClient } from '@angular/common/http';
import { computed, DestroyRef, inject, Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, finalize, map, Observable, of, shareReplay, tap, throwError } from 'rxjs';
import { API_BASE_URL } from '../api/api.config';
import {
  AuthResponse,
  LoginRequest,
  RegisterRequest,
  RegisterResponse,
  Role,
  StoredSession,
} from './auth.models';
import { SESSION_KEY, TokenStorage } from './token-storage';

/** Refresh this long before the access token actually expires. */
const EXPIRY_MARGIN_MS = 30_000;

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly storage = inject(TokenStorage);
  private readonly baseUrl = inject(API_BASE_URL);

  private readonly session = signal<StoredSession | null>(this.storage.read());
  private refreshInFlight$: Observable<string> | null = null;

  readonly user = computed(() => this.session()?.user ?? null);
  readonly isAuthenticated = computed(() => this.session() !== null);
  readonly roles = computed<Role[]>(() => this.user()?.roles ?? []);

  constructor() {
    // Keep tabs in sync: sign-out or token rotation in one tab applies to all (localStorage only).
    const onStorage = (e: StorageEvent) => {
      if (e.key === SESSION_KEY || e.key === null) this.session.set(this.storage.read());
    };
    window.addEventListener('storage', onStorage);
    inject(DestroyRef).onDestroy(() => window.removeEventListener('storage', onStorage));
  }

  hasAnyRole(roles: readonly Role[]): boolean {
    const mine = this.roles();
    return roles.some((r) => mine.includes(r));
  }

  /** Current access token if it is still comfortably valid. */
  validAccessToken(): string | null {
    const s = this.session();
    return s && s.accessTokenExpiresAt - EXPIRY_MARGIN_MS > Date.now() ? s.accessToken : null;
  }

  hasRefreshToken(): boolean {
    return this.session() !== null;
  }

  login(req: LoginRequest): Observable<AuthResponse> {
    return this.http
      .post<AuthResponse>(`${this.baseUrl}/auth/login`, req)
      .pipe(tap((res) => this.store(res, req.rememberMe)));
  }

  register(req: RegisterRequest): Observable<RegisterResponse> {
    return this.http.post<RegisterResponse>(`${this.baseUrl}/auth/register`, req).pipe(
      tap((res) => {
        if (res.status === 'ACTIVE' && res.session) this.store(res.session, false);
      }),
    );
  }

  /**
   * Rotates the refresh token and returns a new access token. Concurrent callers share one
   * request. If the server rejects it but another tab already rotated, that tab's session is adopted.
   */
  refresh(): Observable<string> {
    if (this.refreshInFlight$) return this.refreshInFlight$;
    const current = this.storage.read() ?? this.session();
    if (!current) return throwError(() => new Error('No session'));

    this.refreshInFlight$ = this.http
      .post<AuthResponse>(`${this.baseUrl}/auth/refresh`, { refreshToken: current.refreshToken })
      .pipe(
        map((res) => {
          this.store(res, current.remember);
          return res.accessToken;
        }),
        catchError((err) => {
          const latest = this.storage.read();
          if (latest && latest.refreshToken !== current.refreshToken && latest.accessTokenExpiresAt > Date.now()) {
            this.session.set(latest);
            return of(latest.accessToken);
          }
          this.endSession(true);
          return throwError(() => err);
        }),
        finalize(() => (this.refreshInFlight$ = null)),
        shareReplay(1),
      );
    return this.refreshInFlight$;
  }

  /** Revokes the refresh token server-side (best effort) and goes to the login page. */
  logout(): void {
    const s = this.session();
    this.clear();
    if (s) {
      this.http.post(`${this.baseUrl}/auth/logout`, { refreshToken: s.refreshToken }).subscribe({ error: () => {} });
    }
    void this.router.navigate(['/login']);
  }

  /** Session can't be renewed: drop it and send the user to sign in, returning here afterwards. */
  endSession(expired: boolean): void {
    if (!this.session()) return;
    this.clear();
    const returnUrl = this.router.url;
    if (!returnUrl.startsWith('/login')) {
      void this.router.navigate(['/login'], {
        queryParams: { returnUrl, ...(expired ? { expired: 1 } : {}) },
      });
    }
  }

  /** App start-up: if the stored access token is stale, renew it before the first screen loads. */
  restoreSession(): Observable<unknown> {
    if (!this.session() || this.validAccessToken()) return of(null);
    return this.refresh().pipe(catchError(() => of(null)));
  }

  private store(res: AuthResponse, remember: boolean): void {
    const s: StoredSession = {
      accessToken: res.accessToken,
      accessTokenExpiresAt: Date.now() + res.expiresIn * 1000,
      refreshToken: res.refreshToken,
      remember,
      user: res.user,
    };
    this.storage.write(s);
    this.session.set(s);
  }

  private clear(): void {
    this.storage.clear();
    this.session.set(null);
  }
}
