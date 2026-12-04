import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { Project } from '../project.models';
import { ProjectForm } from './project-form';

const PROJECT: Project = {
  id: 'p1',
  code: 'ZH-1',
  name: 'Zurich West',
  areaName: 'Zurich',
  description: null,
  status: 'DESIGN',
  owner: { id: 'u1', fullName: 'Ada' },
  boundary: null,
  version: 3,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-02T00:00:00Z',
  canEdit: true,
  canDelete: true,
};

describe('ProjectForm', () => {
  let fixture: ComponentFixture<ProjectForm>;
  let backend: HttpTestingController;
  let el: HTMLElement;

  async function setup(id?: string): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [ProjectForm],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    fixture = TestBed.createComponent(ProjectForm);
    if (id) fixture.componentRef.setInput('id', id);
    backend = TestBed.inject(HttpTestingController);
    el = fixture.nativeElement;
    fixture.detectChanges();
    backend.expectOne('/api/v1/projects/owner-candidates').flush([{ id: 'u1', fullName: 'Ada' }]);
  }

  function type(name: string, value: string): void {
    const input = el.querySelector<HTMLInputElement>(`[formcontrolname=${name}]`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function submit(): void {
    el.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
  }

  afterEach(() => backend.verify());

  it('creates a project with trimmed fields and nulls for blanks', async () => {
    await setup();
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    type('name', '  New ring  ');
    type('areaName', '   ');
    submit();

    const req = backend.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/projects');
    expect(req.request.body).toMatchObject({
      name: 'New ring',
      areaName: null,
      code: null,
      status: 'PLANNING',
      boundary: null,
    });
    req.flush({ ...PROJECT, id: 'new' });
  });

  it('does not submit without a name', async () => {
    await setup();
    submit();
    backend.expectNone((r) => r.method === 'POST');
    await fixture.whenStable();
    expect(el.textContent).toContain('Name is required');
  });

  it('sends the loaded version and shows the conflict banner on 409', async () => {
    await setup('p1');
    backend.expectOne('/api/v1/projects/p1').flush(PROJECT);
    await fixture.whenStable();
    type('name', 'Renamed');
    submit();

    const req = backend.expectOne((r) => r.method === 'PUT');
    expect(req.request.body.version).toBe(3);
    req.flush({ status: 409, detail: 'changed' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(el.textContent).toContain('Someone else changed this project');
  });
});
