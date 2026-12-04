import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { errorMessage } from '../../../core/api/problem';
import { AuthService } from '../../../core/auth/auth.service';
import { SurveyStatusChip } from '../../../shared/ui/survey-status-chip';
import { Survey, SURVEY_STATUSES, SurveyStatus } from '../survey.models';
import { SurveysService } from '../surveys.service';

@Component({
  selector: 'app-survey-list',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatTableModule,
    MatPaginatorModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatSelectModule,
    MatIconModule,
    MatProgressBarModule,
    SurveyStatusChip,
  ],
  templateUrl: './survey-list.html',
  styleUrl: './survey-list.scss',
})
export class SurveyList implements OnInit {
  private readonly api = inject(SurveysService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);

  /** ?projectId= narrows the list to one project (e.g. coming from a project page). */
  readonly projectId = input<string>();

  protected readonly canPlan = computed(() => this.auth.hasAnyRole(['ADMIN', 'PLANNER']));
  protected readonly statuses = SURVEY_STATUSES;
  protected readonly columns = ['title', 'project', 'assignee', 'status', 'due', 'points'];

  /** Surveyors land on their own work. */
  protected readonly mine = signal(this.auth.hasAnyRole(['SURVEYOR']) && !this.auth.hasAnyRole(['ADMIN', 'PLANNER']));
  protected readonly statusFilter = new FormControl<SurveyStatus | null>(null);
  protected readonly rows = signal<Survey[]>([]);
  protected readonly total = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.statusFilter.valueChanges.subscribe(() => {
      this.pageIndex.set(0);
      this.load();
    });
    this.load();
  }

  protected setMine(mine: boolean): void {
    this.mine.set(mine);
    this.pageIndex.set(0);
    this.load();
  }

  protected onPage(e: PageEvent): void {
    this.pageIndex.set(e.pageIndex);
    this.pageSize.set(e.pageSize);
    this.load();
  }

  protected open(s: Survey): void {
    void this.router.navigate(['/surveys', s.id]);
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api
      .list({
        projectId: this.projectId() ?? null,
        status: this.statusFilter.value,
        mine: this.mine(),
        page: this.pageIndex(),
        size: this.pageSize(),
      })
      .subscribe({
        next: (page) => {
          this.rows.set(page.content);
          this.total.set(page.totalElements);
          this.loading.set(false);
        },
        error: (err) => {
          this.loading.set(false);
          this.error.set(errorMessage(err));
        },
      });
  }
}
