import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Register } from './register';

describe('Register', () => {
  let fixture: ComponentFixture<Register>;
  let backend: HttpTestingController;
  let el: HTMLElement;

  beforeEach(async () => {
    localStorage.clear();
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [Register],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    fixture = TestBed.createComponent(Register);
    backend = TestBed.inject(HttpTestingController);
    el = fixture.nativeElement;
    await fixture.whenStable();
  });

  afterEach(() => backend.verify());

  function fillValid(): void {
    const values: Record<string, string> = {
      fullName: 'Ada Planner',
      email: 'ada@example.com',
      organization: 'Acme Fiber',
      password: 'fiber2026',
      confirmPassword: 'fiber2026',
    };
    for (const [name, v] of Object.entries(values)) {
      const input = el.querySelector<HTMLInputElement>(`input[formcontrolname=${name}]`)!;
      input.value = v;
      input.dispatchEvent(new Event('input'));
    }
  }

  function submit(): void {
    el.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
  }

  it('shows the approval message when joining an existing organization', async () => {
    fillValid();
    submit();
    backend.expectOne('/api/v1/auth/register').flush(
      { status: 'PENDING_APPROVAL', message: 'An administrator of Acme Fiber must approve it.', session: null },
      { status: 201, statusText: 'Created' },
    );
    await fixture.whenStable();
    expect(el.textContent).toContain('Waiting for approval');
    expect(el.textContent).toContain('An administrator of Acme Fiber must approve it.');
  });

  it('puts a duplicate-email conflict under the email field', async () => {
    fillValid();
    submit();
    backend
      .expectOne('/api/v1/auth/register')
      .flush(
        { status: 409, detail: 'An account with this email already exists.' },
        { status: 409, statusText: 'Conflict' },
      );
    await fixture.whenStable();
    expect(el.querySelector('mat-error')?.textContent).toContain('An account with this email already exists.');
  });
});
