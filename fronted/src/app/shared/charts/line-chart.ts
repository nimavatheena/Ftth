import { afterNextRender, Component, computed, DestroyRef, ElementRef, inject, input, signal } from '@angular/core';
import { formatCount } from '../format';
import { CHART_SHARED_STYLES } from './chart-tooltip';

export interface LineSeries {
  key: string;
  label: string;
  /** CSS color; assign slots in fixed order per entity (never by rank). */
  color: string;
  values: number[];
}

const HEIGHT = 220;
const M = { top: 12, right: 88, bottom: 26, left: 40 };
/** End labels closer than this collide; then only the legend + tooltip identify the series. */
const MIN_LABEL_GAP = 14;

/** Rounds a raw step up to 1, 2 or 5 × 10^n. */
function niceStep(raw: number): number {
  const p = Math.pow(10, Math.floor(Math.log10(raw)));
  const f = raw / p;
  return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * p;
}

/**
 * Multi-series line chart over a shared category axis (e.g. weeks).
 * 2px lines, end dots with a surface ring, hairline grid, legend + direct end labels
 * (dropped when they would collide), crosshair tooltip on hover and arrow keys, table view.
 */
@Component({
  selector: 'app-line-chart',
  template: `
    @if (table()) {
      <table class="viz-table">
        <caption class="sr-only">{{ caption() }}</caption>
        <thead>
          <tr>
            <th scope="col">{{ categoryHeader() }}</th>
            @for (s of series(); track s.key) {
              <th scope="col" class="num">{{ s.label }}</th>
            }
          </tr>
        </thead>
        <tbody>
          @for (label of labels(); track $index; let i = $index) {
            <tr>
              <td>{{ label }}</td>
              @for (s of series(); track s.key) {
                <td class="num">{{ format()(s.values[i] ?? 0) }}</td>
              }
            </tr>
          }
        </tbody>
      </table>
    } @else {
      @if (series().length > 1) {
        <ul class="legend">
          @for (s of series(); track s.key) {
            <li><span class="key" [style.background]="s.color"></span>{{ s.label }}</li>
          }
        </ul>
      }
      <div class="plot">
        @if (width() > 0) {
          <svg
            [attr.width]="width()"
            [attr.height]="height"
            role="img"
            tabindex="0"
            [attr.aria-label]="caption() + '. Use left and right arrow keys to read values.'"
            (mousemove)="onMove($event)"
            (mouseleave)="active.set(null)"
            (keydown)="onKey($event)"
            (blur)="active.set(null)"
          >
            @for (t of geo().ticks; track t.value) {
              <line class="grid" [attr.x1]="m.left" [attr.x2]="width() - geo().right" [attr.y1]="t.y" [attr.y2]="t.y" />
              <text class="tick" [attr.x]="m.left - 8" [attr.y]="t.y + 4" text-anchor="end">{{ formatTick(t.value) }}</text>
            }
            <line class="axis" [attr.x1]="m.left" [attr.x2]="width() - geo().right" [attr.y1]="geo().baseY" [attr.y2]="geo().baseY" />
            @for (x of geo().xLabels; track x.i) {
              <text class="tick" [attr.x]="x.x" [attr.y]="height - 6" text-anchor="middle">{{ x.label }}</text>
            }

            @if (active() !== null) {
              <line class="crosshair" [attr.x1]="geo().xs[active()!]" [attr.x2]="geo().xs[active()!]" [attr.y1]="m.top" [attr.y2]="geo().baseY" />
            }

            @for (s of geo().lines; track s.key) {
              <path class="line" [attr.d]="s.d" [attr.stroke]="s.color" />
              <circle class="dot" [attr.cx]="s.endX" [attr.cy]="s.endY" r="4" [attr.fill]="s.color" />
              @if (geo().showEndLabels) {
                <text class="end-label" [attr.x]="s.endX + 10" [attr.y]="s.endY + 4">{{ s.label }}</text>
              }
              @if (active() !== null) {
                <circle class="dot" [attr.cx]="geo().xs[active()!]" [attr.cy]="s.ys[active()!]" r="4" [attr.fill]="s.color" />
              }
            }
          </svg>
        }
        @if (active() !== null) {
          <div class="tip" role="tooltip" [style.left.px]="tipLeft()" [style.top.px]="m.top">
            <div class="tip-title">{{ labels()[active()!] }}</div>
            @for (s of series(); track s.key) {
              <div class="tip-row">
                <span class="k"><span class="swatch" [style.background]="s.color"></span>{{ s.label }}</span>
                <span class="v">{{ format()(s.values[active()!] ?? 0) }}</span>
              </div>
            }
          </div>
        }
      </div>
    }
  `,
  styles: `
    :host { display: block; }
    .plot { position: relative; }
    svg { display: block; outline: none; overflow: visible; }
    svg:focus-visible { outline: 2px solid var(--viz-1); outline-offset: 4px; border-radius: 4px; }
    .grid { stroke: var(--viz-grid); stroke-width: 1; shape-rendering: crispEdges; }
    .axis { stroke: var(--viz-axis); stroke-width: 1; shape-rendering: crispEdges; }
    .crosshair { stroke: var(--viz-axis); stroke-width: 1; }
    .tick { fill: var(--viz-ink-2); font: var(--mat-sys-label-small); font-variant-numeric: tabular-nums; }
    .line { fill: none; stroke-width: 2; stroke-linejoin: round; stroke-linecap: round; }
    .dot { stroke: var(--viz-surface); stroke-width: 2; }
    .end-label { fill: var(--viz-ink); font: var(--mat-sys-label-medium); }
    .legend { list-style: none; display: flex; flex-wrap: wrap; gap: 4px 16px; margin: 0 0 8px; padding: 0; }
    .legend li { display: flex; align-items: center; gap: 6px; color: var(--viz-ink-2); font: var(--mat-sys-body-small); }
    .key { width: 14px; height: 3px; border-radius: 2px; }
    ${CHART_SHARED_STYLES}
    /* after the shared styles: this tooltip is positioned inside the plot, not the viewport */
    .tip { position: absolute; }
  `,
})
export class LineChart {
  readonly labels = input.required<string[]>();
  readonly series = input.required<LineSeries[]>();
  readonly format = input<(v: number) => string>(formatCount);
  readonly table = input(false);
  readonly caption = input('');
  readonly categoryHeader = input('Period');

  protected readonly height = HEIGHT;
  protected readonly m = M;
  protected readonly width = signal(0);
  protected readonly active = signal<number | null>(null);

  protected readonly geo = computed(() => {
    const w = this.width();
    const n = this.labels().length;
    const innerH = HEIGHT - M.top - M.bottom;
    const rawMax = Math.max(0, ...this.series().flatMap((s) => s.values));
    const step = niceStep(Math.max(rawMax, 4) / 4);
    const top = Math.max(step * 4, Math.ceil(rawMax / step) * step);
    const y = (v: number) => M.top + innerH * (1 - v / top);

    // End labels depend only on the y scale; decide first so their gutter is reclaimed when hidden.
    const ends = this.series()
      .map((s) => y(s.values[n - 1] ?? 0))
      .sort((a, b) => a - b);
    const showEndLabels =
      this.series().length <= 4 && ends.every((v, i) => i === 0 || v - ends[i - 1] >= MIN_LABEL_GAP);
    const right = showEndLabels ? M.right : 24;

    const innerW = Math.max(1, w - M.left - right);
    const xs = Array.from({ length: n }, (_, i) => M.left + (n > 1 ? (innerW * i) / (n - 1) : innerW / 2));

    const ticks = [];
    for (let v = 0; v <= top + 1e-9; v += step) ticks.push({ value: v, y: y(v) });

    const every = n > 8 ? 3 : 1;
    const xLabels = this.labels()
      .map((label, i) => ({ i, label, x: xs[i] }))
      .filter((l) => (n - 1 - l.i) % every === 0);

    const lines = this.series().map((s) => {
      const ys = xs.map((_, i) => y(s.values[i] ?? 0));
      return {
        key: s.key,
        label: s.label,
        color: s.color,
        ys,
        d: ys.map((yy, i) => `${i ? 'L' : 'M'}${xs[i].toFixed(1)},${yy.toFixed(1)}`).join(''),
        endX: xs[n - 1] ?? M.left,
        endY: ys[n - 1] ?? y(0),
      };
    });

    return { xs, ticks, xLabels, lines, showEndLabels, right, baseY: y(0) };
  });

  protected readonly tipLeft = computed(() => {
    const i = this.active();
    if (i === null) return 0;
    const x = this.geo().xs[i];
    return x + 230 > this.width() ? x - 230 : x + 14;
  });

  constructor() {
    const host = inject(ElementRef<HTMLElement>).nativeElement as HTMLElement;
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const ro = new ResizeObserver(([entry]) => this.width.set(Math.floor(entry.contentRect.width)));
      ro.observe(host);
      destroyRef.onDestroy(() => ro.disconnect());
    });
  }

  protected formatTick(v: number): string {
    return formatCount(v);
  }

  protected onMove(e: MouseEvent): void {
    const svg = e.currentTarget as SVGElement;
    const mx = e.clientX - svg.getBoundingClientRect().left;
    const xs = this.geo().xs;
    if (!xs.length) return;
    let best = 0;
    for (let i = 1; i < xs.length; i++) {
      if (Math.abs(xs[i] - mx) < Math.abs(xs[best] - mx)) best = i;
    }
    this.active.set(best);
  }

  protected onKey(e: KeyboardEvent): void {
    const n = this.labels().length;
    if (!n) return;
    const cur = this.active() ?? n - 1;
    if (e.key === 'ArrowLeft') this.active.set(Math.max(0, cur - 1));
    else if (e.key === 'ArrowRight') this.active.set(Math.min(n - 1, cur + 1));
    else if (e.key === 'Escape') this.active.set(null);
    else return;
    e.preventDefault();
  }
}
