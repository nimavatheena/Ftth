import { Component, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { Activity } from '../../features/dashboard/dashboard.models';
import { enumLabel, timeAgo } from '../format';

const ICONS: Record<string, string> = {
  CREATE: 'add_circle',
  UPDATE: 'edit',
  DELETE: 'delete',
  STATUS_CHANGE: 'sync_alt',
  IMPORT: 'upload',
  EXPORT: 'download',
  REGISTER: 'person_add',
};

@Component({
  selector: 'app-activity-feed',
  imports: [MatIconModule, RouterLink],
  template: `
    @if (items().length === 0) {
      <p class="empty">No activity yet.</p>
    } @else {
      <ul>
        @for (a of items(); track a.id) {
          <li>
            <mat-icon class="icon" aria-hidden="true">{{ icon(a.action) }}</mat-icon>
            <div class="text">
              <div class="summary">
                @if (linkProjects() && a.projectId && a.action !== 'DELETE') {
                  <a [routerLink]="['/projects', a.projectId]">{{ text(a) }}</a>
                } @else {
                  {{ text(a) }}
                }
              </div>
              <div class="meta">
                {{ a.userName ?? 'System' }} · <time [attr.datetime]="a.createdAt" [title]="a.createdAt">{{ ago(a.createdAt) }}</time>
              </div>
            </div>
          </li>
        }
      </ul>
    }
  `,
  styles: `
    ul { list-style: none; margin: 0; padding: 0; }
    li { display: flex; gap: 12px; padding: 10px 0; border-bottom: 1px solid var(--mat-sys-outline-variant); }
    li:last-child { border-bottom: 0; }
    .icon { color: var(--mat-sys-on-surface-variant); flex: none; }
    .text { min-width: 0; }
    .summary { font: var(--mat-sys-body-medium); overflow-wrap: anywhere; }
    .summary a { color: var(--mat-sys-primary); text-decoration: none; }
    .summary a:hover { text-decoration: underline; }
    .meta { color: var(--mat-sys-on-surface-variant); font: var(--mat-sys-body-small); }
    .empty { color: var(--mat-sys-on-surface-variant); margin: 8px 0; }
  `,
})
export class ActivityFeed {
  readonly items = input.required<Activity[]>();
  readonly linkProjects = input(true);

  protected icon(action: string): string {
    return ICONS[action] ?? 'history';
  }

  protected text(a: Activity): string {
    return a.summary ?? `${enumLabel(a.action)} ${a.entityType.toLowerCase()}`;
  }

  protected ago(iso: string): string {
    return timeAgo(iso);
  }
}
