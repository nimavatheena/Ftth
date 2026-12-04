import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router, RouterLink } from '@angular/router';
import { catchError, map, of, startWith, Subject, switchMap } from 'rxjs';
import { errorMessage } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { BarDatum, BarList } from '../../shared/charts/bar-list';
import { LineChart, LineSeries } from '../../shared/charts/line-chart';
import { Segment, SegmentedBar } from '../../shared/charts/segmented-bar';
import { enumLabel, formatKm, timeAgo } from '../../shared/format';
import { ExtentMap, MapArea } from '../../shared/map/extent-map';
import { ActivityFeed } from '../../shared/ui/activity-feed';
import { KpiTiles } from '../../shared/ui/kpi-tiles';
import { StatusChip } from '../../shared/ui/status-chip';
import { DashboardSummary } from './dashboard.models';
import { DashboardService } from './dashboard.service';

type State = { state: 'loading' } | { state: 'error'; message: string } | { state: 'ready'; data: DashboardSummary };

const ASSET_LABELS: Record<string, string> = {
  OLT: 'OLT',
  FDT: 'FDT (cabinet)',
  FAT: 'FDB / FAT',
  SPLITTER: 'Splitter',
  SPLICE_CLOSURE: 'Splice closure',
  HANDHOLE: 'Handhole',
  POLE: 'Pole',
  CUSTOMER: 'Customer (ONT)',
};

@Component({
  selector: 'app-dashboard',
  imports: [
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatProgressBarModule,
    KpiTiles,
    BarList,
    SegmentedBar,
    LineChart,
    ExtentMap,
    ActivityFeed,
    StatusChip,
  ],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard {
  private readonly api = inject(DashboardService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  protected readonly user = this.auth.user;
  protected readonly canCreate = computed(() => this.auth.hasAnyRole(['ADMIN', 'PLANNER']));

  private readonly reload$ = new Subject<void>();
  protected readonly status = toSignal(
    this.reload$.pipe(
      startWith(undefined),
      switchMap(() =>
        this.api.summary().pipe(
          map((data): State => ({ state: 'ready', data })),
          catchError((err) => of<State>({ state: 'error', message: errorMessage(err) })),
          startWith<State>({ state: 'loading' }),
        ),
      ),
    ),
    { requireSync: true },
  );

  /** Per-chart "show as table" toggles. */
  protected readonly tables = signal({ assets: false, fiber: false, surveys: false });

  protected readonly data = computed(() => {
    const s = this.status();
    return s.state === 'ready' ? s.data : null;
  });

  protected readonly assetBars = computed<BarDatum[]>(() =>
    Object.entries(this.data()?.assetsByType ?? {}).map(([key, value]) => ({
      key,
      label: ASSET_LABELS[key] ?? enumLabel(key),
      value,
    })),
  );

  // Fixed slot per cable type (entity -> color), never by rank.
  protected readonly fiberSegments = computed<Segment[]>(() => {
    const f = this.data()?.fiberKmByCableType;
    if (!f) return [];
    return [
      { key: 'FEEDER', label: 'Feeder', value: f.FEEDER, color: 'var(--viz-1)' },
      { key: 'DISTRIBUTION', label: 'Distribution', value: f.DISTRIBUTION, color: 'var(--viz-2)' },
      { key: 'DROP', label: 'Drop', value: f.DROP, color: 'var(--viz-3)' },
    ];
  });

  protected readonly weekLabels = computed(() =>
    (this.data()?.surveyTimeline ?? []).map((w) =>
      new Date(`${w.weekStart}T00:00:00`).toLocaleDateString(undefined, { day: 'numeric', month: 'short' }),
    ),
  );

  protected readonly surveySeries = computed<LineSeries[]>(() => {
    const t = this.data()?.surveyTimeline ?? [];
    return [
      { key: 'created', label: 'Assigned', color: 'var(--viz-1)', values: t.map((w) => w.created) },
      { key: 'submitted', label: 'Submitted', color: 'var(--viz-2)', values: t.map((w) => w.submitted) },
      { key: 'approved', label: 'Approved', color: 'var(--viz-3)', values: t.map((w) => w.approved) },
    ];
  });

  protected readonly mapAreas = computed<MapArea[]>(() =>
    (this.data()?.projectExtents ?? []).map((e) => ({ id: e.id, name: e.name, bbox: e.bbox })),
  );

  protected readonly formatKm = formatKm;

  protected retry(): void {
    this.reload$.next();
  }

  protected toggleTable(key: 'assets' | 'fiber' | 'surveys', on: boolean): void {
    this.tables.update((t) => ({ ...t, [key]: on }));
  }

  protected openProject(id: string): void {
    void this.router.navigate(['/projects', id]);
  }

  protected ago(iso: string): string {
    return timeAgo(iso);
  }
}
