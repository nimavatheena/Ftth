import { Component, computed, input } from '@angular/core';
import { formatCount } from '../format';
import { CHART_SHARED_STYLES, ChartTooltip } from './chart-tooltip';

export interface BarDatum {
  key: string;
  label: string;
  value: number;
}

/**
 * Horizontal bars, one series: label · bar · value at the tip.
 * Single hue (no legend — the card title names the series), 16px bars with a 4px
 * rounded data end and a square baseline, hover/focus tooltip, optional table view.
 */
@Component({
  selector: 'app-bar-list',
  template: `
    @if (table()) {
      <table class="viz-table">
        <caption class="sr-only">{{ caption() }}</caption>
        <thead>
          <tr><th scope="col">{{ categoryHeader() }}</th><th scope="col" class="num">{{ valueHeader() }}</th></tr>
        </thead>
        <tbody>
          @for (d of data(); track d.key) {
            <tr><td>{{ d.label }}</td><td class="num">{{ format()(d.value) }}</td></tr>
          }
        </tbody>
      </table>
    } @else {
      <div class="bars" role="list" [attr.aria-label]="caption()">
        @for (d of data(); track d.key) {
          <div
            class="row"
            role="listitem"
            tabindex="0"
            [class.active]="tip.item() === d"
            [attr.aria-label]="d.label + ': ' + format()(d.value)"
            (mouseenter)="tip.showAtPointer(d, $event)"
            (mousemove)="tip.move($event)"
            (mouseleave)="tip.hide()"
            (focus)="tip.showAtElement(d, $any($event.target))"
            (blur)="tip.hide()"
          >
            <span class="label">{{ d.label }}</span>
            <span class="track">
              <span class="bar" [style.--ratio]="ratio(d.value)"></span>
              <span class="value">{{ format()(d.value) }}</span>
            </span>
          </div>
        }
      </div>
      @if (tip.item(); as d) {
        <div class="tip" role="tooltip" [style.left.px]="tip.x()" [style.top.px]="tip.y()">
          <div class="tip-title">{{ d.label }}</div>
          <div class="tip-row"><span class="k">{{ valueHeader() }}</span><span class="v">{{ format()(d.value) }}</span></div>
          <div class="tip-row"><span class="k">Share</span><span class="v">{{ share(d.value) }}</span></div>
        </div>
      }
    }
  `,
  styles: `
    :host { display: block; }
    .bars { display: flex; flex-direction: column; gap: 6px; }
    .row {
      display: grid;
      grid-template-columns: minmax(84px, 34%) 1fr;
      align-items: center;
      gap: 10px;
      padding: 3px 4px;
      border-radius: 6px;
      outline: none;
      cursor: default;
    }
    .row.active, .row:focus-visible { background: var(--viz-1-wash); }
    .label {
      color: var(--viz-ink-2);
      font: var(--mat-sys-body-small);
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .track { display: flex; align-items: center; min-width: 0; border-left: 1px solid var(--viz-axis); }
    .bar {
      display: block;
      width: calc((100% - 64px) * var(--ratio, 0));
      height: 16px;
      background: var(--viz-1);
      border-radius: 0 4px 4px 0;
      flex: none;
    }
    .value {
      margin-left: 6px;
      color: var(--viz-ink);
      font: var(--mat-sys-label-medium);
      font-variant-numeric: tabular-nums;
      white-space: nowrap;
    }
    ${CHART_SHARED_STYLES}
  `,
})
export class BarList {
  readonly data = input.required<BarDatum[]>();
  readonly format = input<(v: number) => string>(formatCount);
  readonly table = input(false);
  readonly caption = input('');
  readonly categoryHeader = input('Type');
  readonly valueHeader = input('Count');

  protected readonly tip = new ChartTooltip<BarDatum>();
  private readonly max = computed(() => Math.max(0, ...this.data().map((d) => d.value)));
  private readonly total = computed(() => this.data().reduce((s, d) => s + d.value, 0));

  /** 0..1 of the longest bar. The CSS leaves 64px for the value label at the tip, so it never overflows. */
  protected ratio(v: number): number {
    return this.max() > 0 ? v / this.max() : 0;
  }

  protected share(v: number): string {
    return this.total() > 0 ? `${Math.round((v / this.total()) * 100)}%` : '—';
  }
}
