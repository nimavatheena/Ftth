import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, provideRouter, RouterStateSnapshot, UrlTree } from '@angular/router';
import { authGuard, guestGuard, roleGuard } from './auth.guards';
import { Role, StoredSession } from './auth.models';
import { SESSION_KEY } from './token-storage';

function signInAs(...roles: Role[]): void {
  const s: StoredSession = {
    accessToken: 'a',
    accessTokenExpiresAt: Date.now() + 600_000,
    refreshToken: 'r',
    remember: false,
    user: {
      id: 'u',
      fullName: 'U',
      email: 'u@example.com',
      organizationId: 'o',
      organizationName: 'O',
      roles,
      enabled: true,
      lastLoginAt: null,
      createdAt: '',
    },
  };
  sessionStorage.setItem(SESSION_KEY, JSON.stringify(s));
}

function run(guard: typeof authGuard, data: Record<string, unknown> = {}, url = '/map'): unknown {
  TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient()] });
  const route = { data } as unknown as ActivatedRouteSnapshot;
  const state = { url } as RouterStateSnapshot;
  return TestBed.runInInjectionContext(() => guard(route, state));
}

describe('auth guards', () => {
  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });

  it('authGuard sends anonymous users to login with a return url', () => {
    const result = run(authGuard) as UrlTree;
    expect(result.toString()).toBe('/login?returnUrl=%2Fmap');
  });

  it('authGuard lets signed-in users through', () => {
    signInAs('VIEWER');
    expect(run(authGuard)).toBe(true);
  });

  it('guestGuard redirects signed-in users away from login', () => {
    signInAs('VIEWER');
    expect((run(guestGuard) as UrlTree).toString()).toBe('/dashboard');
  });

  it('roleGuard allows a matching role', () => {
    signInAs('ADMIN');
    expect(run(roleGuard, { roles: ['ADMIN'] })).toBe(true);
  });

  it('roleGuard sends other roles to /forbidden', () => {
    signInAs('PLANNER', 'SURVEYOR');
    expect((run(roleGuard, { roles: ['ADMIN'] }) as UrlTree).toString()).toBe('/forbidden');
  });

  it('roleGuard ignores routes without role data', () => {
    signInAs('VIEWER');
    expect(run(roleGuard, {})).toBe(true);
  });
});
