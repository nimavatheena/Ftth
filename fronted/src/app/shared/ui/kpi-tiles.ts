import { Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { Kpis } from '../../features/dashboard/dashboard.models';
import { formatCount, formatKm } from '../format';

interface Tile {
  key: string;
  label: string;
  value: string;
  icon: string;
  hint?: string;
}

/** Stat tiles: label · value (auto-compact). Survey completion is a meter (fill on a lighter same-hue track). */
@Component({
  selector: 'app-kpi-tiles',
  imports: [MatIconModule],
  template: `
    @for (t of tiles(); track t.key) {
      <section class="tile" [attr.aria-label]="t.label + ': ' + t.value">
        <div class="label"><mat-icon aria-hidden="true">{{ t.icon }}</mat-icon>{{ t.label }}</div>
        <div class="value">{{ t.value }}</div>
        @if (t.hint) {
          <div class="hint">{{ t.hint }}</div>
        }
      </section>
    }
    <section class="tile" [attr.aria-label]="'Survey completion: ' + completionText()">
      <div class="label"><mat-icon aria-hidden="true">fact_check</mat-icon>Survey completion</div>
      <div class="value">{{ completionText() }}</div>
      <div
        class="meter"
        role="meter"
        aria-label="Survey completion"
        aria-valuemin="0"
        aria-valuemax="100"
        [attr.aria-valuenow]="kpis().surveyCompletionPercent ?? 0"
      >
        <div class="fill" [style.width.%]="kpis().surveyCompletionPercent ?? 0"></div>
      </div>
    </section>
  `,
  styles: `
    :host {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
      gap: 12px;
    }
    .tile {
      padding: 14px 16px;
      border-radius: 12px;
      background: var(--viz-surface);
      border: 1px solid var(--mat-sys-outline-variant);
      min-width: 0;
    }
    .label {
      display: flex;
      align-items: center;
      gap: 6px;
      color: var(--viz-ink-2);
      font: var(--mat-sys-body-small);
    }
    .label mat-icon { font-size: 18px; width: 18px; height: 18px; }
    .value {
      margin-top: 6px;
      font: 600 28px/1.2 var(--mat-sys-body-large-font, Roboto, sans-serif);
      color: var(--viz-ink);
    }
    .hint { margin-top: 2px; color: var(--viz-ink-2); font: var(--mat-sys-body-small); }
    .meter {
      margin-top: 10px;
      height: 8px;
      border-radius: 4px;
      background: var(--viz-1-track);
      overflow: hidden;
    }
    .fill { height: 100%; background: var(--viz-1); border-radius: 4px; }
  `,
})
export class KpiTiles {
  readonly kpis = input.required<Kpis>();
  /** Hide the project count (e.g. on a single project's page). */
  readonly showProjects = input(true);

  protected readonly tiles = computed<Tile[]>(() => {
    const k = this.kpis();
    const tiles: Tile[] = [
      { key: 'fiber', label: 'Fiber length', value: formatKm(k.totalFiberKm), icon: 'cable' },
      { key: 'homes', label: 'Homes passed', value: formatCount(k.homesPassed), icon: 'home' },
      { key: 'splitters', label: 'Splitters', value: formatCount(k.splitters), icon: 'call_split' },
      { key: 'poles', label: 'Poles', value: formatCount(k.poles), icon: 'electric_bolt' },
      { key: 'handholes', label: 'Handholes', value: formatCount(k.handholes), icon: 'crop_square' },
    ];
    if (this.showProjects()) {
      tiles.unshift({ key: 'projects', label: 'Projects', value: formatCount(k.totalProjects), icon: 'folder_open' });
    }
    return tiles;
  });

  protected readonly completionText = computed(() => {
    const p = this.kpis().surveyCompletionPercent;
    return p === null ? '—' : `${Math.round(p)}%`;
  });
}
