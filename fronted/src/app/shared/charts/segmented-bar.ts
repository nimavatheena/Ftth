import { afterNextRender, Component, computed, DestroyRef, ElementRef, inject, input, signal } from '@angular/core';
import { CHART_SHARED_STYLES, ChartTooltip } from './chart-tooltip';

export interface Segment {
  key: string;
  label: string;
  value: number;
  /** CSS color, e.g. 'var(--viz-1)' — assign slots in fixed order per entity. */
  color: string;
}

interface Part extends Segment {
  share: number;
  showLabel: boolean;
}

/** Inline share label needs this much room (text + padding) or it is omitted. */
const MIN_LABEL_PX = 48;

/**
 * One whole split into parts (tall segmented bar): 28px, 2px surface gaps, 4px corners,
 * share printed inside when it fits. The legend names parts in block order with their amounts.
 */
@Component({
  selector: 'app-segmented-bar',
  template: `
    @if (total() === 0) {
      <p class="empty">{{ emptyText() }}</p>
    } @else if (table()) {
      <table class="viz-table">
        <caption class="sr-only">{{ caption() }}</caption>
        <thead>
          <tr>
            <th scope="col">{{ categoryHeader() }}</th>
            <th scope="col" class="num">{{ valueHeader() }}</th>
            <th scope="col" class="num">Share</th>
          </tr>
        </thead>
        <tbody>
          @for (p of parts(); track p.key) {
            <tr><td>{{ p.label }}</td><td class="num">{{ format()(p.value) }}</td><td class="num">{{ pct(p.share) }}</td></tr>
          }
        </tbody>
      </table>
    } @else {
      <div class="bar" role="list" [attr.aria-label]="caption()">
        @for (p of parts(); track p.key) {
          @if (p.value > 0) {
            <div
              class="part"
              role="listitem"
              tabindex="0"
              [style.flex-grow]="p.value"
              [style.background]="p.color"
              [attr.aria-label]="p.label + ': ' + format()(p.value) + ', ' + pct(p.share)"
              (mouseenter)="tip.showAtPointer(p, $event)"
              (mousemove)="tip.move($event)"
              (mouseleave)="tip.hide()"
              (focus)="tip.showAtElement(p, $any($event.target))"
              (blur)="tip.hide()"
            >
              @if (p.showLabel) {
                <span class="inside">{{ pct(p.share) }}</span>
              }
            </div>
          }
        }
      </div>
      <ul class="legend">
        @for (p of parts(); track p.key) {
          <li>
            <span class="swatch" [style.background]="p.color"></span>
            <span class="name">{{ p.label }}</span>
            <span class="amount">{{ format()(p.value) }}</span>
          </li>
        }
      </ul>
      @if (tip.item(); as p) {
        <div class="tip" role="tooltip" [style.left.px]="tip.x()" [style.top.px]="tip.y()">
          <div class="tip-title">{{ p.label }}</div>
          <div class="tip-row"><span class="k">{{ valueHeader() }}</span><span class="v">{{ format()(p.value) }}</span></div>
          <div class="tip-row"><span class="k">Share</span><span class="v">{{ pct(p.share) }}</span></div>
        </div>
      }
    }
  `,
  styles: `
    :host { display: block; }
    .bar { display: flex; gap: 2px; height: 28px; }
    .part {
      flex: 1 1 0;
      min-width: 2px;
      border-radius: 4px;
      display: flex;
      align-items: center;
      padding-left: 8px;
      outline: none;
    }
    .part:focus-visible { outline: 2px solid var(--viz-ink); outline-offset: 2px; }
    .inside { color: #ffffff; font: var(--mat-sys-label-medium); white-space: nowrap; }
    .legend { list-style: none; margin: 12px 0 0; padding: 0; display: flex; flex-wrap: wrap; gap: 6px 18px; }
    .legend li { display: flex; align-items: center; gap: 6px; font: var(--mat-sys-body-small); }
    .legend .name { color: var(--viz-ink-2); }
    .legend .amount { color: var(--viz-ink); font-variant-numeric: tabular-nums; }
    .empty { margin: 8px 0; color: var(--viz-ink-2); font: var(--mat-sys-body-medium); }
    ${CHART_SHARED_STYLES}
  `,
})
export class SegmentedBar {
  readonly segments = input.required<Segment[]>();
  readonly format = input<(v: number) => string>((v) => String(v));
  readonly table = input(false);
  readonly caption = input('');
  readonly emptyText = input('No data yet.');
  readonly categoryHeader = input('Type');
  readonly valueHeader = input('Value');

  protected readonly tip = new ChartTooltip<Part>();
  private readonly width = signal(0);

  protected readonly total = computed(() => this.segments().reduce((s, x) => s + Math.max(0, x.value), 0));
  protected readonly parts = computed<Part[]>(() => {
    const total = this.total();
    const w = this.width();
    return this.segments().map((s) => {
      const share = total > 0 ? Math.max(0, s.value) / total : 0;
      return { ...s, share, showLabel: w * share >= MIN_LABEL_PX };
    });
  });

  constructor() {
    const host = inject(ElementRef<HTMLElement>).nativeElement as HTMLElement;
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const ro = new ResizeObserver(([entry]) => this.width.set(entry.contentRect.width));
      ro.observe(host);
      destroyRef.onDestroy(() => ro.disconnect());
    });
  }

  protected pct(share: number): string {
    return `${Math.round(share * 100)}%`;
  }
}
