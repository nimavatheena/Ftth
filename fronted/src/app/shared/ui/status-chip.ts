import { Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { ProjectStatus } from '../../features/projects/project.models';
import { enumLabel } from '../format';

const ICONS: Record<ProjectStatus, string> = {
  PLANNING: 'edit_note',
  DESIGN: 'design_services',
  IN_PROGRESS: 'construction',
  ON_HOLD: 'pause_circle',
  COMPLETED: 'check_circle',
  ARCHIVED: 'inventory_2',
};

/** Project lifecycle status: icon + label (never color alone). */
@Component({
  selector: 'app-status-chip',
  imports: [MatIconModule],
  template: `<mat-icon aria-hidden="true">{{ icon() }}</mat-icon>{{ label() }}`,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 2px 10px 2px 6px;
      border-radius: 12px;
      font: var(--mat-sys-label-medium);
      white-space: nowrap;
      background: var(--mat-sys-surface-container-high);
      color: var(--mat-sys-on-surface);
    }
    :host(.archived) { color: var(--mat-sys-on-surface-variant); }
    mat-icon { font-size: 16px; width: 16px; height: 16px; }
  `,
  host: { '[class.archived]': "status() === 'ARCHIVED'" },
})
export class StatusChip {
  readonly status = input.required<ProjectStatus>();
  protected readonly icon = computed(() => ICONS[this.status()] ?? 'circle');
  protected readonly label = computed(() => enumLabel(this.status()));
}
