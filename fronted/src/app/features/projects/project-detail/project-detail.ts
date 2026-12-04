import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { errorMessage } from '../../../core/api/problem';
import { timeAgo } from '../../../shared/format';
import { ExtentMap, MapArea } from '../../../shared/map/extent-map';
import { ActivityFeed } from '../../../shared/ui/activity-feed';
import { ConfirmDeleteData, ConfirmDeleteDialog } from '../../../shared/ui/confirm-delete-dialog';
import { KpiTiles } from '../../../shared/ui/kpi-tiles';
import { StatusChip } from '../../../shared/ui/status-chip';
import { DashboardSummary } from '../../dashboard/dashboard.models';
import { DashboardService } from '../../dashboard/dashboard.service';
import { Project } from '../project.models';
import { ProjectsService } from '../projects.service';

@Component({
  selector: 'app-project-detail',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatTooltipModule,
    StatusChip,
    KpiTiles,
    ExtentMap,
    ActivityFeed,
  ],
  templateUrl: './project-detail.html',
  styleUrl: './project-detail.scss',
})
export class ProjectDetail implements OnInit {
  private readonly projects = inject(ProjectsService);
  private readonly dashboard = inject(DashboardService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);

  /** Route param. */
  readonly id = input.required<string>();

  protected readonly project = signal<Project | null>(null);
  protected readonly summary = signal<DashboardSummary | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly deleting = signal(false);

  protected readonly mapAreas = computed<MapArea[]>(() => {
    const p = this.project();
    if (!p) return [];
    if (p.boundary) return [{ id: p.id, name: p.name, geometry: p.boundary }];
    const ext = this.summary()?.projectExtents[0];
    return ext ? [{ id: p.id, name: p.name, bbox: ext.bbox }] : [];
  });

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    forkJoin({ project: this.projects.get(this.id()), summary: this.dashboard.summary(this.id()) }).subscribe({
      next: ({ project, summary }) => {
        this.project.set(project);
        this.summary.set(summary);
        this.loading.set(false);
      },
      error: (err) => {
        this.error.set(errorMessage(err, 'This project could not be loaded.'));
        this.loading.set(false);
      },
    });
  }

  protected confirmDelete(): void {
    const p = this.project();
    if (!p) return;
    const data: ConfirmDeleteData = {
      title: 'Delete project?',
      message:
        'This permanently deletes the project together with its whole network design (assets, cables, ducts, zones) and all surveys. This cannot be undone.',
      confirmText: p.name,
    };
    this.dialog
      .open(ConfirmDeleteDialog, { data, width: '440px' })
      .afterClosed()
      .subscribe((ok) => {
        if (!ok) return;
        this.deleting.set(true);
        this.projects.delete(p.id).subscribe({
          next: () => {
            this.snack.open(`Deleted “${p.name}”`, undefined, { duration: 4000 });
            void this.router.navigate(['/projects']);
          },
          error: (err) => {
            this.deleting.set(false);
            this.snack.open(errorMessage(err), 'OK', { duration: 6000 });
          },
        });
      });
  }

  protected ago(iso: string): string {
    return timeAgo(iso);
  }
}
