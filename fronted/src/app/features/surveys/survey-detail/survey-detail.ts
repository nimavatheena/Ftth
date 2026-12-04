import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { errorMessage } from '../../../core/api/problem';
import { timeAgo } from '../../../shared/format';
import { AuthImage } from '../../../shared/ui/auth-image';
import { CommentData, CommentDialog } from '../../../shared/ui/comment-dialog';
import { ConfirmData, ConfirmDialog } from '../../../shared/ui/confirm-dialog';
import { SurveyStatusChip } from '../../../shared/ui/survey-status-chip';
import { PhotoDialog } from '../photo-dialog';
import { SurveyMap } from '../survey-map/survey-map';
import {
  ACTION_LABELS,
  BUILDING_TYPES,
  DUCT_AVAILABILITY,
  OBSTRUCTIONS,
  optionLabel,
  Photo,
  POLE_CONDITIONS,
  Survey,
  SurveyAction,
  SurveyPoint,
} from '../survey.models';
import { SurveysService } from '../surveys.service';

@Component({
  selector: 'app-survey-detail',
  imports: [DatePipe, RouterLink, MatButtonModule, MatIconModule, MatProgressBarModule, SurveyStatusChip, SurveyMap, AuthImage],
  templateUrl: './survey-detail.html',
  styleUrl: './survey-detail.scss',
})
export class SurveyDetail implements OnInit {
  private readonly api = inject(SurveysService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);

  readonly id = input.required<string>();

  protected readonly survey = signal<Survey | null>(null);
  protected readonly points = signal<SurveyPoint[]>([]);
  protected readonly selectedId = signal<string | null>(null);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly actionLabels = ACTION_LABELS;
  /** Primary first: the action the viewer most likely came for. */
  protected readonly actions = computed(() => {
    const order: SurveyAction[] = ['SUBMIT', 'APPROVE', 'START', 'REJECT', 'REOPEN'];
    const allowed = this.survey()?.permissions.actions ?? [];
    return order.filter((a) => allowed.includes(a));
  });
  protected readonly homes = computed(() => this.points().reduce((s, p) => s + (p.properties.homesCount ?? 0), 0));

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    forkJoin({ survey: this.api.get(this.id()), points: this.api.points(this.id()) }).subscribe({
      next: ({ survey, points }) => {
        this.survey.set(survey);
        this.points.set(points.features);
        this.loading.set(false);
      },
      error: (err) => {
        this.error.set(errorMessage(err, 'This survey could not be loaded.'));
        this.loading.set(false);
      },
    });
  }

  protected run(action: SurveyAction): void {
    const s = this.survey();
    if (!s) return;
    if (action === 'REJECT' || action === 'APPROVE') {
      const data: CommentData =
        action === 'REJECT'
          ? {
              title: 'Reject survey?',
              message: `${s.assignee?.fullName ?? 'The surveyor'} will see your comment and can fix and resubmit.`,
              label: 'What needs to be fixed?',
              confirmLabel: 'Reject',
              required: true,
            }
          : { title: 'Approve survey?', label: 'Comment (optional)', confirmLabel: 'Approve', required: false };
      this.dialog
        .open(CommentDialog, { data })
        .afterClosed()
        .subscribe((comment: string | undefined) => {
          if (comment !== undefined) this.transition(action, comment || undefined);
        });
      return;
    }
    this.transition(action);
  }

  private transition(action: SurveyAction, comment?: string): void {
    this.busy.set(true);
    this.api.transition(this.id(), action, comment).subscribe({
      next: (s) => {
        this.survey.set(s);
        this.busy.set(false);
        this.snack.open(`Survey ${s.status.toLowerCase().replace('_', ' ')}`, undefined, { duration: 3000 });
      },
      error: (err) => {
        this.busy.set(false);
        this.snack.open(errorMessage(err), 'OK', { duration: 6000 });
      },
    });
  }

  protected confirmDelete(): void {
    const s = this.survey();
    if (!s) return;
    const data: ConfirmData = {
      title: `Delete “${s.title}”?`,
      message: `This deletes the task with its ${s.pointCount} captured points and ${s.photoCount} photos. This cannot be undone.`,
      confirmLabel: 'Delete',
      destructive: true,
    };
    this.dialog
      .open(ConfirmDialog, { data, width: '420px' })
      .afterClosed()
      .subscribe((ok) => {
        if (!ok) return;
        this.api.delete(s.id).subscribe({
          next: () => {
            this.snack.open('Survey deleted', undefined, { duration: 3000 });
            void this.router.navigate(['/surveys']);
          },
          error: (err) => this.snack.open(errorMessage(err), 'OK', { duration: 6000 }),
        });
      });
  }

  protected select(id: string): void {
    this.selectedId.set(id);
    document.getElementById(`pt-${id}`)?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
  }

  /** One stable loader per photo, so re-rendering doesn't refetch the image. */
  private readonly loaders = new Map<string, () => ReturnType<SurveysService['photoBlob']>>();

  protected photoLoader(photo: Photo) {
    let loader = this.loaders.get(photo.id);
    if (!loader) {
      loader = () => this.api.photoBlob(this.id(), photo.id);
      this.loaders.set(photo.id, loader);
    }
    return loader;
  }

  protected openPhoto(photo: Photo): void {
    this.dialog.open(PhotoDialog, {
      data: { load: this.photoLoader(photo), caption: photo.caption },
      maxWidth: '96vw',
      maxHeight: '96vh',
    });
  }

  protected label(kind: 'pole' | 'duct' | 'obstruction' | 'building', v: string | null): string {
    const opts = { pole: POLE_CONDITIONS, duct: DUCT_AVAILABILITY, obstruction: OBSTRUCTIONS, building: BUILDING_TYPES }[kind];
    return optionLabel(opts, v);
  }

  protected ago(iso: string): string {
    return timeAgo(iso);
  }
}
