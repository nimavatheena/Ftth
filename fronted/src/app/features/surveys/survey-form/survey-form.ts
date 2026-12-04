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
import { catchError, finalize, of } from 'rxjs';
import { errorMessage, problemOf } from '../../../core/api/problem';
import { PolygonGeometry } from '../../../core/geo/geojson';
import { BoundaryEditor } from '../../projects/boundary-editor/boundary-editor';
import { Project, UserRef } from '../../projects/project.models';
import { ProjectsService } from '../../projects/projects.service';
import { Survey, SurveyRequest } from '../survey.models';
import { SurveysService } from '../surveys.service';

/** Create (/surveys/new?projectId=) or edit (/surveys/:id/edit) a survey task. */
@Component({
  selector: 'app-survey-form',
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
  templateUrl: './survey-form.html',
  styleUrl: './survey-form.scss',
})
export class SurveyForm implements OnInit {
  private readonly api = inject(SurveysService);
  private readonly projectsApi = inject(ProjectsService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);

  /** Route param when editing. */
  readonly id = input<string>();
  /** Query param when creating from a project. */
  readonly projectId = input<string>();

  protected readonly isEdit = computed(() => !!this.id());
  protected readonly projects = signal<Project[]>([]);
  protected readonly assignees = signal<UserRef[]>([]);
  protected readonly area = signal<PolygonGeometry | null>(null);
  protected readonly ready = signal(false);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly conflict = signal(false);
  protected readonly projectName = signal<string | null>(null);
  private version: number | undefined;

  protected readonly form = inject(NonNullableFormBuilder).group({
    projectId: ['', Validators.required],
    title: ['', [Validators.required, Validators.maxLength(150)]],
    description: ['', Validators.maxLength(4000)],
    assigneeId: [''],
    dueDate: [''],
  });

  ngOnInit(): void {
    this.api.assigneeCandidates().pipe(catchError(() => of([]))).subscribe((a) => this.assignees.set(a));
    const id = this.id();
    if (id) {
      this.load(id);
      return;
    }
    this.projectsApi
      .list({ q: '', status: null, page: 0, size: 100, sort: 'name,asc' })
      .pipe(catchError(() => of({ content: [] as Project[] })))
      .subscribe((p) => this.projects.set(p.content));
    if (this.projectId()) this.form.controls.projectId.setValue(this.projectId()!);
    this.ready.set(true);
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
    const req: SurveyRequest = {
      title: v.title.trim(),
      description: v.description.trim() || null,
      assigneeId: v.assigneeId || null,
      dueDate: v.dueDate || null,
      area: this.area(),
      version: this.version,
    };
    const id = this.id();
    this.saving.set(true);
    this.error.set(null);
    (id ? this.api.update(id, req) : this.api.create(v.projectId, req))
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (s) => {
          this.snack.open(id ? 'Survey saved' : 'Survey created and assigned', undefined, { duration: 3000 });
          void this.router.navigate(['/surveys', s.id]);
        },
        error: (err) => {
          if (problemOf(err)?.status === 409) this.conflict.set(true);
          this.error.set(errorMessage(err));
        },
      });
  }

  private load(id: string): void {
    this.ready.set(false);
    this.api.get(id).subscribe({
      next: (s) => this.fill(s),
      error: (err) => this.error.set(errorMessage(err)),
    });
  }

  private fill(s: Survey): void {
    if (!s.permissions.canEdit) {
      void this.router.navigate(['/surveys', s.id]);
      return;
    }
    this.version = s.version;
    this.projectName.set(s.projectName);
    this.form.reset({
      projectId: s.projectId,
      title: s.title,
      description: s.description ?? '',
      assigneeId: s.assignee?.id ?? '',
      dueDate: s.dueDate ?? '',
    });
    if (s.assignee && !this.assignees().some((a) => a.id === s.assignee!.id)) {
      this.assignees.update((a) => [...a, s.assignee!]);
    }
    this.area.set(s.area);
    this.conflict.set(false);
    this.error.set(null);
    this.ready.set(true);
  }
}
