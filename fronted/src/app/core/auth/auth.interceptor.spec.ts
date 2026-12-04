import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { authInterceptor } from './auth.interceptor';
import { AuthResponse, StoredSession, User } from './auth.models';
import { SESSION_KEY } from './token-storage';
import { AuthService } from './auth.service';

const USER: User = {
  id: 'u1',
  fullName: 'Ada Planner',
  email: 'ada@example.com',
  organizationId: 'o1',
  organizationName: 'Acme',
  roles: ['PLANNER'],
  enabled: true,
  lastLoginAt: null,
  createdAt: '2026-01-01T00:00:00Z',
};

function seedSession(accessTokenExpiresAt: number): void {
  const s: StoredSession = {
    accessToken: 'access-1',
    accessTokenExpiresAt,
    refreshToken: 'refresh-1',
    remember: false,
    user: USER,
  };
  sessionStorage.setItem(SESSION_KEY, JSON.stringify(s));
}

function refreshed(n: number): AuthResponse {
  return {
    accessToken: `access-${n}`,
    refreshToken: `refresh-${n}`,
    tokenType: 'Bearer',
    expiresIn: 900,
    refreshTokenExpiresAt: '2030-01-01T00:00:00Z',
    user: USER,
  };
}

describe('authInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  function setup(): void {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  }

  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });

  afterEach(() => backend.verify());

  it('adds the bearer token to API calls', () => {
    seedSession(Date.now() + 10 * 60_000);
    setup();

    http.get('/api/v1/projects').subscribe();
    expect(backend.expectOne('/api/v1/projects').request.headers.get('Authorization')).toBe('Bearer access-1');
  });

  it('does not add a token to non-API or public auth calls', () => {
    seedSession(Date.now() + 10 * 60_000);
    setup();

    http.get('https://tile.openstreetmap.org/1/1/1.png').subscribe();
    http.post('/api/v1/auth/login', {}).subscribe();
    expect(backend.expectOne('https://tile.openstreetmap.org/1/1/1.png').request.headers.has('Authorization')).toBe(false);
    expect(backend.expectOne('/api/v1/auth/login').request.headers.has('Authorization')).toBe(false);
  });

  it('refreshes an expired access token before sending', () => {
    seedSession(Date.now() - 1000);
    setup();

    http.get('/api/v1/projects').subscribe();
    const refresh = backend.expectOne('/api/v1/auth/refresh');
    expect(refresh.request.body).toEqual({ refreshToken: 'refresh-1' });
    refresh.flush(refreshed(2));

    expect(backend.expectOne('/api/v1/projects').request.headers.get('Authorization')).toBe('Bearer access-2');
  });

  it('on 401 refreshes once and retries; concurrent requests share one refresh', () => {
    seedSession(Date.now() + 10 * 60_000);
    setup();

    http.get('/api/v1/a').subscribe();
    http.get('/api/v1/b').subscribe();
    backend.expectOne('/api/v1/a').flush(null, { status: 401, statusText: 'Unauthorized' });
    backend.expectOne('/api/v1/b').flush(null, { status: 401, statusText: 'Unauthorized' });

    backend.expectOne('/api/v1/auth/refresh').flush(refreshed(2));

    expect(backend.expectOne('/api/v1/a').request.headers.get('Authorization')).toBe('Bearer access-2');
    expect(backend.expectOne('/api/v1/b').request.headers.get('Authorization')).toBe('Bearer access-2');
  });

  it('ends the session and goes to login when refresh fails', () => {
    seedSession(Date.now() + 10 * 60_000);
    setup();
    const router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    let failed = false;

    http.get('/api/v1/projects').subscribe({ error: () => (failed = true) });
    backend.expectOne('/api/v1/projects').flush(null, { status: 401, statusText: 'Unauthorized' });
    backend.expectOne('/api/v1/auth/refresh').flush(null, { status: 401, statusText: 'Unauthorized' });

    expect(failed).toBe(true);
    expect(TestBed.inject(AuthService).isAuthenticated()).toBe(false);
    expect(sessionStorage.getItem(SESSION_KEY)).toBeNull();
    expect(navigate).toHaveBeenCalledWith(['/login'], expect.objectContaining({ queryParams: expect.objectContaining({ expired: 1 }) }));
  });
});
