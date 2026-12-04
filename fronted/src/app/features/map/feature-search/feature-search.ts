import { Component, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { catchError, debounceTime, distinctUntilChanged, filter, of, switchMap, tap } from 'rxjs';
import { SearchResult, typeLabel } from '../feature.models';
import { NetworkService } from '../network.service';

/** Search box: finds features of the project by name or code; emits the chosen hit. */
@Component({
  selector: 'app-feature-search',
  imports: [ReactiveFormsModule, MatAutocompleteModule, MatFormFieldModule, MatInputModule, MatIconModule],
  template: `
    <mat-form-field appearance="outline" subscriptSizing="dynamic" class="field">
      <mat-icon matPrefix>search</mat-icon>
      <input
        matInput
        [formControl]="query"
        [matAutocomplete]="auto"
        placeholder="Find by name or code"
        aria-label="Find a feature by name or code"
      />
      <mat-autocomplete #auto="matAutocomplete" (optionSelected)="choose($event.option.value)" [displayWith]="display">
        @for (r of results(); track r.id) {
          <mat-option [value]="r">
            <span class="name">{{ r.name ?? r.code }}</span>
            <span class="meta">{{ label(r) }}@if (r.name && r.code) { · {{ r.code }} }</span>
          </mat-option>
        }
        @if (searched() && results().length === 0) {
          <mat-option disabled>No matches</mat-option>
        }
      </mat-autocomplete>
    </mat-form-field>
  `,
  styles: `
    .field { width: 100%; }
    .name { margin-right: 8px; }
    .meta { color: var(--mat-sys-on-surface-variant); font: var(--mat-sys-body-small); }
  `,
})
export class FeatureSearch {
  readonly projectId = input.required<string>();
  readonly picked = output<SearchResult>();

  protected readonly query = new FormControl<string | SearchResult>('', { nonNullable: true });
  protected readonly results = signal<SearchResult[]>([]);
  protected readonly searched = signal(false);
  private readonly api = inject(NetworkService);

  constructor() {
    this.query.valueChanges
      .pipe(
        filter((v): v is string => typeof v === 'string'),
        debounceTime(250),
        distinctUntilChanged(),
        tap((q) => {
          if (!q.trim()) {
            this.results.set([]);
            this.searched.set(false);
          }
        }),
        filter((q) => q.trim().length > 0),
        switchMap((q) => this.api.search(this.projectId(), q).pipe(catchError(() => of([] as SearchResult[])))),
        takeUntilDestroyed(),
      )
      .subscribe((r) => {
        this.results.set(r);
        this.searched.set(true);
      });
  }

  protected readonly display = (r: SearchResult | string | null): string =>
    typeof r === 'string' ? r : r ? (r.name ?? r.code ?? '') : '';

  protected label(r: SearchResult): string {
    return typeLabel(r.layer, r.type);
  }

  protected choose(r: SearchResult): void {
    this.picked.emit(r);
  }
}
