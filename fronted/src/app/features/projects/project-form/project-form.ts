import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { errorMessage, problemOf } from '../../../core/api/problem';
import { AuthService } from '../../../core/auth/auth.service';
import { PolygonGeometry } from '../../../core/geo/geojson';
import { enumLabel } from '../../../shared/format';
import { BoundaryEditor } from '../boundary-editor/boundary-editor';
import { Project, PROJECT_STATUSES, ProjectRequest, ProjectStatus, UserRef } from '../project.models';
import { ProjectsService } from '../projects.service';

/** Create (/projects/new) or edit (/projects/:id/edit) a project. */
@Component({
  selector: 'app-project-form',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    BoundaryEditor,
  ],
  templateUrl: './project-form.html',
  styleUrl: './project-form.scss',
})
export class ProjectForm implements OnInit {
  private readonly api = inject(ProjectsService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly auth = inject(AuthService);

  /** Route param; absent when creating. */
  readonly id = input<string>();

  protected readonly isEdit = computed(() => !!this.id());
  protected readonly statuses = PROJECT_STATUSES;
  protected readonly owners = signal<UserRef[]>([]);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly conflict = signal(false);
  protected readonly boundary = signal<PolygonGeometry | null>(null);
  /** The editor map is created once data is loaded, so it starts at the right place. */
  protected readonly ready = signal(false);

  private version: number | undefined;

  protected readonly form = inject(NonNullableFormBuilder).group({
    name: ['', [Validators.required, Validators.maxLength(150)]],
    code: ['', Validators.maxLength(30)],
    areaName: ['', Validators.maxLength(150)],
    status: ['PLANNING' as ProjectStatus, Validators.required],
    ownerId: [''],
    description: ['', Validators.maxLength(4000)],
  });

  ngOnInit(): void {
    this.api.ownerCandidates().subscribe({ next: (o) => this.owners.set(o), error: () => this.owners.set([]) });
    const id = this.id();
    if (id) {
      this.load(id);
    } else {
      this.form.controls.ownerId.setValue(this.auth.user()?.id ?? '');
      this.ready.set(true);
    }
  }

  protected label(s: string): string {
    return enumLabel(s);
  }

  protected reload(): void {
    const id = this.id();
    if (id) this.load(id);
  }

  protected save(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const req: ProjectRequest = {
      name: v.name.trim(),
      code: v.code.trim() || null,
      areaName: v.areaName.trim() || null,
      description: v.description.trim() || null,
      status: v.status,
      ownerId: v.ownerId || null,
      boundary: this.boundary(),
      version: this.version,
    };
    const id = this.id();
    this.saving.set(true);
    this.error.set(null);
    this.conflict.set(false);
    (id ? this.api.update(id, req) : this.api.create(req))
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (p) => {
          this.form.markAsPristine();
          this.snack.open(id ? 'Project saved' : 'Project created', undefined, { duration: 3000 });
          void this.router.navigate(['/projects', p.id]);
        },
        error: (err) => this.showError(err),
      });
  }

  private load(id: string): void {
    this.ready.set(false); // re-create the boundary editor with the loaded shape
    this.loading.set(true);
    this.api
      .get(id)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (p) => this.fill(p),
        error: (err) => this.error.set(errorMessage(err)),
      });
  }

  private fill(p: Project): void {
    if (!p.canEdit) {
      void this.router.navigate(['/projects', p.id]);
      return;
    }
    this.version = p.version;
    this.form.reset({
      name: p.name,
      code: p.code ?? '',
      areaName: p.areaName ?? '',
      status: p.status,
      ownerId: p.owner?.id ?? '',
      description: p.description ?? '',
    });
    // Keep a current owner selectable even if they no longer qualify (e.g. role changed).
    if (p.owner && !this.owners().some((o) => o.id === p.owner!.id)) {
      this.owners.update((o) => [...o, p.owner!]);
    }
    this.boundary.set(p.boundary);
    this.conflict.set(false);
    this.error.set(null);
    this.ready.set(true);
  }

  private showError(err: unknown): void {
    const problem = problemOf(err);
    if (problem?.status === 409) {
      this.conflict.set(true);
      return;
    }
    for (const [field, message] of Object.entries(problem?.errors ?? {})) {
      this.form.get(field)?.setErrors({ server: message });
    }
    this.error.set(errorMessage(err));
  }
}
