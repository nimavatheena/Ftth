import { signal } from '@angular/core';

/** Shared tooltip state for HTML charts: fixed-position box that follows the pointer or a focused mark. */
export class ChartTooltip<T> {
  readonly item = signal<T | null>(null);
  readonly x = signal(0);
  readonly y = signal(0);

  showAtPointer(item: T, e: MouseEvent): void {
    this.item.set(item);
    this.move(e);
  }

  move(e: MouseEvent): void {
    // Keep the box on screen: flip to the left of the pointer near the right edge.
    const flip = e.clientX > window.innerWidth - 220;
    this.x.set(flip ? e.clientX - 212 : e.clientX + 14);
    this.y.set(e.clientY + 14);
  }

  showAtElement(item: T, el: Element): void {
    const r = el.getBoundingClientRect();
    this.item.set(item);
    this.x.set(Math.min(r.left + 24, window.innerWidth - 220));
    this.y.set(r.bottom + 6);
  }

  hide(): void {
    this.item.set(null);
  }
}

/** Styles shared by all chart tooltips and table views (inlined into each chart's styles). */
export const CHART_SHARED_STYLES = `
  .tip {
    position: fixed;
    z-index: 1000;
    pointer-events: none;
    min-width: 140px;
    max-width: 220px;
    padding: 8px 10px;
    border-radius: 8px;
    background: var(--viz-surface);
    color: var(--viz-ink);
    border: 1px solid var(--viz-grid);
    box-shadow: 0 4px 16px rgb(0 0 0 / 14%);
    font: var(--mat-sys-body-small);
  }
  .tip-title { font-weight: 600; margin-bottom: 4px; }
  .tip-row { display: flex; align-items: center; gap: 6px; justify-content: space-between; }
  .tip-row .k { display: flex; align-items: center; gap: 6px; color: var(--viz-ink-2); }
  .tip-row .v { font-variant-numeric: tabular-nums; color: var(--viz-ink); }
  .swatch { width: 10px; height: 10px; border-radius: 50%; flex: none; }
  .viz-table { width: 100%; border-collapse: collapse; font: var(--mat-sys-body-medium); color: var(--viz-ink); }
  .viz-table th, .viz-table td { text-align: left; padding: 6px 8px; border-bottom: 1px solid var(--viz-grid); }
  .viz-table th { color: var(--viz-ink-2); font-weight: 500; }
  .viz-table td.num, .viz-table th.num { text-align: right; font-variant-numeric: tabular-nums; }
`;
