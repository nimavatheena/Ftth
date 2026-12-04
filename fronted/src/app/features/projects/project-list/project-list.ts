import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSortModule, Sort } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged } from 'rxjs';
import { errorMessage } from '../../../core/api/problem';
import { AuthService } from '../../../core/auth/auth.service';
import { enumLabel, timeAgo } from '../../../shared/format';
import { StatusChip } from '../../../shared/ui/status-chip';
import { Project, PROJECT_STATUSES, ProjectStatus } from '../project.models';
import { ProjectsService } from '../projects.service';

@Component({
  selector: 'app-project-list',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatTableModule,
    MatSortModule,
    MatPaginatorModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    StatusChip,
  ],
  templateUrl: './project-list.html',
  styleUrl: './project-list.scss',
})
export class ProjectList {
  private readonly api = inject(ProjectsService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);

  protected readonly canCreate = computed(() => this.auth.hasAnyRole(['ADMIN', 'PLANNER']));
  protected readonly statuses = PROJECT_STATUSES;
  protected readonly columns = ['name', 'areaName', 'status', 'owner', 'updatedAt'];

  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly statusFilter = new FormControl<ProjectStatus | null>(null);

  protected readonly rows = signal<Project[]>([]);
  protected readonly total = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly sort = signal<Sort>({ active: 'updatedAt', direction: 'desc' });
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly filtered = computed(() => this.loaded() && (!!this.searchText() || !!this.statusValue()));

  private readonly loaded = signal(false);
  private readonly searchText = signal('');
  private readonly statusValue = signal<ProjectStatus | null>(null);

  constructor() {
    this.search.valueChanges.pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed()).subscribe((v) => {
      this.searchText.set(v);
      this.pageIndex.set(0);
      this.load();
    });
    this.statusFilter.valueChanges.pipe(takeUntilDestroyed()).subscribe((v) => {
      this.statusValue.set(v);
      this.pageIndex.set(0);
      this.load();
    });
    this.load();
  }

  protected onSort(s: Sort): void {
    this.sort.set(s.direction ? s : { active: 'updatedAt', direction: 'desc' });
    this.pageIndex.set(0);
    this.load();
  }

  protected onPage(e: PageEvent): void {
    this.pageIndex.set(e.pageIndex);
    this.pageSize.set(e.pageSize);
    this.load();
  }

  protected open(p: Project): void {
    void this.router.navigate(['/projects', p.id]);
  }

  protected clearFilters(): void {
    this.search.setValue('');
    this.statusFilter.setValue(null);
  }

  protected label(s: string): string {
    return enumLabel(s);
  }

  protected ago(iso: string): string {
    return timeAgo(iso);
  }

  protected load(): void {
    const s = this.sort();
    this.loading.set(true);
    this.error.set(null);
    this.api
      .list({
        q: this.search.value,
        status: this.statusFilter.value,
        page: this.pageIndex(),
        size: this.pageSize(),
        sort: `${s.active},${s.direction}`,
      })
      .subscribe({
        next: (page) => {
          this.rows.set(page.content);
          this.total.set(page.totalElements);
          this.loading.set(false);
          this.loaded.set(true);
        },
        error: (err) => {
          this.loading.set(false);
          this.error.set(errorMessage(err));
        },
      });
  }
}
