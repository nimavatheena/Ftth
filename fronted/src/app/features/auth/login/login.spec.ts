import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { Login, safeReturnUrl } from './login';

describe('Login', () => {
  let fixture: ComponentFixture<Login>;
  let backend: HttpTestingController;
  let el: HTMLElement;

  beforeEach(async () => {
    localStorage.clear();
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [Login],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    fixture = TestBed.createComponent(Login);
    backend = TestBed.inject(HttpTestingController);
    el = fixture.nativeElement;
    await fixture.whenStable();
  });

  afterEach(() => backend.verify());

  function fill(email: string, password: string): void {
    const set = (sel: string, v: string) => {
      const input = el.querySelector<HTMLInputElement>(sel)!;
      input.value = v;
      input.dispatchEvent(new Event('input'));
    };
    set('input[formcontrolname=email]', email);
    set('input[formcontrolname=password]', password);
  }

  function submit(): void {
    el.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
  }

  it('does not call the API when the form is invalid', async () => {
    submit();
    await fixture.whenStable();
    backend.expectNone('/api/v1/auth/login');
    expect(el.textContent).toContain('Email is required');
  });

  it('shows the server message on failure', async () => {
    fill('ada@example.com', 'wrong-password1');
    submit();
    backend
      .expectOne('/api/v1/auth/login')
      .flush({ status: 401, detail: 'Invalid email or password.' }, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();
    expect(el.querySelector('[role=alert]')?.textContent).toContain('Invalid email or password.');
  });

  it('navigates to the return url after signing in', async () => {
    fixture.componentRef.setInput('returnUrl', '/map');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fill('ada@example.com', 'fiber2026');
    submit();
    const req = backend.expectOne('/api/v1/auth/login');
    expect(req.request.body).toEqual({ email: 'ada@example.com', password: 'fiber2026', rememberMe: false });
    req.flush({
      accessToken: 'a',
      refreshToken: 'r',
      tokenType: 'Bearer',
      expiresIn: 900,
      refreshTokenExpiresAt: '2030-01-01T00:00:00Z',
      user: { id: 'u', fullName: 'Ada', email: 'ada@example.com', roles: ['PLANNER'] },
    });
    await fixture.whenStable();
    expect(navigate).toHaveBeenCalledWith('/map');
  });
});

describe('safeReturnUrl', () => {
  it('keeps in-app paths and rejects anything else', () => {
    expect(safeReturnUrl('/map?x=1')).toBe('/map?x=1');
    expect(safeReturnUrl(undefined)).toBe('/dashboard');
    expect(safeReturnUrl('https://evil.example')).toBe('/dashboard');
    expect(safeReturnUrl('//evil.example')).toBe('/dashboard');
    expect(safeReturnUrl('/login')).toBe('/dashboard');
  });
});
