import { DecimalPipe } from '@angular/common';
import { Component, computed, input, OnInit, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import {
  AnalysisResult,
  BUDGET_CLASSES,
  CustomerPath,
  Issue,
  LOSS_STATUS_STYLE,
  LossSettings,
  SEVERITY_STYLE,
} from '../network-logic.models';

/** "Check network" side panel: settings, summary, issues and per-customer loss budgets. */
@Component({
  selector: 'app-analysis-panel',
  imports: [
    DecimalPipe,
    FormsModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatIconModule,
    MatProgressBarModule,
    MatTooltipModule,
  ],
  templateUrl: './analysis-panel.html',
  styleUrl: './analysis-panel.scss',
})
export class AnalysisPanel implements OnInit {
  readonly result = input<AnalysisResult | null>(null);
  readonly running = input(false);
  readonly error = input<string | null>(null);
  readonly settings = input.required<LossSettings>();

  readonly run = output<LossSettings>();
  readonly close = output<void>();
  readonly locate = output<{ layer: 'assets' | 'cables' | null; id: string | null; lon: number; lat: number }>();

  protected readonly classes = BUDGET_CLASSES;
  protected readonly lossStyle = LOSS_STATUS_STYLE;
  protected readonly severityStyle = SEVERITY_STYLE;
  protected readonly tab = signal<'issues' | 'customers'>('issues');
  protected readonly expanded = signal<string | null>(null);

  protected readonly worst = computed(() => (this.result()?.customers ?? []).slice(0, 200));
  protected readonly issues = computed(() => (this.result()?.issues ?? []).slice(0, 300));

  protected budgetDb = 28;
  protected marginDb = 3;

  ngOnInit(): void {
    this.budgetDb = this.settings().budgetDb;
    this.marginDb = this.settings().marginDb;
  }

  protected submit(): void {
    this.run.emit({ ...this.settings(), budgetDb: Number(this.budgetDb), marginDb: Number(this.marginDb) });
  }

  protected goIssue(i: Issue): void {
    this.locate.emit({ layer: i.layer, id: i.featureId, lon: i.lon, lat: i.lat });
  }

  protected goCustomer(c: CustomerPath): void {
    this.locate.emit({ layer: 'assets', id: c.assetId, lon: c.lon, lat: c.lat });
  }

  protected toggle(id: string): void {
    this.expanded.update((cur) => (cur === id ? null : id));
  }

  protected km(m: number): string {
    return m >= 1000 ? `${(m / 1000).toFixed(2)} km` : `${Math.round(m)} m`;
  }
}
