import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { Observable } from 'rxjs';
import { AuthImage } from '../../shared/ui/auth-image';

export interface PhotoDialogData {
  load: () => Observable<Blob>;
  caption: string | null;
}

/** Full-size view of a survey photo. */
@Component({
  selector: 'app-photo-dialog',
  imports: [MatDialogModule, MatButtonModule, MatIconModule, AuthImage],
  template: `
    <div class="frame">
      <app-auth-image [load]="data.load" [alt]="data.caption ?? 'Survey photo'" />
      <button mat-icon-button mat-dialog-close class="close" aria-label="Close"><mat-icon>close</mat-icon></button>
    </div>
    @if (data.caption) {
      <p class="caption">{{ data.caption }}</p>
    }
  `,
  styles: `
    .frame { position: relative; }
    app-auth-image { width: min(90vw, 1200px); height: min(80vh, 900px); background: #000; }
    app-auth-image ::ng-deep img { object-fit: contain; }
    .close { position: absolute; top: 8px; right: 8px; background: rgb(0 0 0 / 50%); color: #fff; }
    .caption { margin: 8px 16px 12px; font: var(--mat-sys-body-medium); }
  `,
})
export class PhotoDialog {
  protected readonly data = inject<PhotoDialogData>(MAT_DIALOG_DATA);
}
