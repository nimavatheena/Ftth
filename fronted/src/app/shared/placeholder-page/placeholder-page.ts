import { Component, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

/** Simple message page (later-phase modules, access denied). Inputs are bound from route data. */
@Component({
  selector: 'app-placeholder-page',
  imports: [MatIconModule],
  template: `
    <section class="placeholder">
      <mat-icon>{{ icon() }}</mat-icon>
      <h1>{{ heading() }}</h1>
      <p>{{ message() }}</p>
    </section>
  `,
  styles: `
    .placeholder {
      margin: auto;
      padding: 48px 16px;
      max-width: 480px;
      text-align: center;
      color: var(--mat-sys-on-surface-variant);
    }
    mat-icon {
      font-size: 48px;
      width: 48px;
      height: 48px;
      color: var(--mat-sys-primary);
    }
    h1 {
      font: var(--mat-sys-headline-small);
      color: var(--mat-sys-on-surface);
      margin: 12px 0 4px;
    }
  `,
})
export class PlaceholderPage {
  readonly heading = input('Coming soon');
  readonly icon = input('construction');
  readonly message = input('');
}
