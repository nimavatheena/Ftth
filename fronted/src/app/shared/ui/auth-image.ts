import { Component, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { Observable } from 'rxjs';

/**
 * Shows an image that needs the bearer token (an <img src> can't send it): the bytes are
 * fetched through HttpClient (so the auth interceptor applies) and shown via an object URL.
 */
@Component({
  selector: 'app-auth-image',
  template: `
    @if (url(); as u) {
      <img [src]="u" [alt]="alt()" loading="lazy" />
    } @else if (failed()) {
      <span class="placeholder" role="img" [attr.aria-label]="alt() + ' (unavailable)'">!</span>
    } @else {
      <span class="placeholder" aria-hidden="true"></span>
    }
  `,
  styles: `
    :host { display: block; overflow: hidden; background: var(--mat-sys-surface-container-high); }
    img { width: 100%; height: 100%; object-fit: cover; display: block; }
    .placeholder {
      display: grid; place-items: center; width: 100%; height: 100%;
      color: var(--mat-sys-on-surface-variant); font: var(--mat-sys-title-medium);
    }
  `,
})
export class AuthImage {
  /** Called once per source to fetch the image bytes. */
  readonly load = input.required<() => Observable<Blob>>();
  readonly alt = input('');

  protected readonly url = signal<string | null>(null);
  protected readonly failed = signal(false);

  constructor() {
    effect((onCleanup) => {
      const sub = this.load()().subscribe({
        next: (blob) => this.url.set(URL.createObjectURL(blob)),
        error: () => this.failed.set(true),
      });
      onCleanup(() => sub.unsubscribe());
    });
    inject(DestroyRef).onDestroy(() => {
      const u = this.url();
      if (u) URL.revokeObjectURL(u);
    });
  }
}
