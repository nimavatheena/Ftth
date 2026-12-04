import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, Observable, of, switchMap, throwError } from 'rxjs';
import { API_BASE_URL } from '../api/api.config';
import { AuthService } from './auth.service';

/** Auth endpoints that must never carry (or trigger a refresh of) an access token. */
const PUBLIC_AUTH = /\/auth\/(login|register|refresh|logout)$/;

/**
 * Adds the bearer token to API calls. Renews an expiring token before sending, and on a
 * 401 refreshes once and retries. If renewal fails the session ends (-> login page).
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const baseUrl = inject(API_BASE_URL);

  if (!req.url.startsWith(baseUrl) || PUBLIC_AUTH.test(req.url) || !auth.hasRefreshToken()) {
    return next(req);
  }

  const withToken = (token: string) => req.clone({ setHeaders: { Authorization: `Bearer ${token}` } });
  const fresh = auth.validAccessToken();
  const token$: Observable<string> = fresh ? of(fresh) : auth.refresh();

  return token$.pipe(
    switchMap((token) =>
      next(withToken(token)).pipe(
        catchError((err: unknown) => {
          if (err instanceof HttpErrorResponse && err.status === 401) {
            // Token revoked/rotated server-side (e.g. role change): one refresh + retry.
            return auth.refresh().pipe(switchMap((t) => next(withToken(t))));
          }
          return throwError(() => err);
        }),
      ),
    ),
  );
};
