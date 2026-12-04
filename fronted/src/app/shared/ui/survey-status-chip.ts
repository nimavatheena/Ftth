import { Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { SURVEY_STATUS_STYLE, SurveyStatus } from '../../features/surveys/survey.models';

/** Survey workflow status: icon + label, with the status color as a third cue (never color alone). */
@Component({
  selector: 'app-survey-status-chip',
  imports: [MatIconModule],
  template: `<mat-icon aria-hidden="true" [style.color]="style().color">{{ style().icon }}</mat-icon>{{ style().label }}`,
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
    mat-icon { font-size: 16px; width: 16px; height: 16px; }
  `,
})
export class SurveyStatusChip {
  readonly status = input.required<SurveyStatus>();
  protected readonly style = computed(() => SURVEY_STATUS_STYLE[this.status()]);
}
