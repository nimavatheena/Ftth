import { KeyValuePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { finalize } from 'rxjs';
import { errorMessage } from '../../../core/api/problem';
import { formatBytes } from '../../../shared/image';
import { ASSET_TYPES, CABLE_TYPES, DUCT_TYPES, ZONE_TYPES } from '../feature.models';
import { ImportOptions, ImportReport } from '../network-logic.models';
import { NetworkService } from '../network.service';

export interface ImportDialogData {
  projectId: string;
}

const MAX_BYTES = 25 * 1024 * 1024;

/**
 * Two-step import: "Check file" (dry run: counts and errors, nothing written), then "Import".
 * The server imports all features or none. Closes with `true` after a successful import.
 */
@Component({
  selector: 'app-import-dialog',
  imports: [KeyValuePipe, FormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatSelectModule, MatIconModule, MatProgressBarModule],
  templateUrl: './import-dialog.html',
  styleUrl: './import-dialog.scss',
})
export class ImportDialog {
  private readonly data = inject<ImportDialogData>(MAT_DIALOG_DATA);
  private readonly api = inject(NetworkService);
  private readonly ref = inject(MatDialogRef<ImportDialog, boolean>);

  protected readonly assetTypes = ASSET_TYPES;
  protected readonly cableTypes = CABLE_TYPES;
  protected readonly ductTypes = DUCT_TYPES;
  protected readonly zoneTypes = ZONE_TYPES;

  protected readonly file = signal<File | null>(null);
  protected readonly busy = signal(false);
  protected readonly report = signal<ImportReport | null>(null);
  protected readonly error = signal<string | null>(null);

  protected options: ImportOptions = {
    dryRun: true,
    defaultAssetType: null,
    defaultLineLayer: 'cables',
    defaultCableType: null,
    defaultDuctType: null,
    defaultZoneType: null,
  };

  protected readonly formatBytes = formatBytes;

  protected pick(input: HTMLInputElement): void {
    const f = input.files?.[0] ?? null;
    input.value = '';
    this.report.set(null);
    this.error.set(null);
    if (f && f.size > MAX_BYTES) {
      this.error.set('The file is larger than 25 MB.');
      this.file.set(null);
      return;
    }
    this.file.set(f);
  }

  /** Any change to the defaults invalidates the previous check. */
  protected changed(): void {
    this.report.set(null);
  }

  protected check(): void {
    this.send(true);
  }

  protected import(): void {
    this.send(false);
  }

  private send(dryRun: boolean): void {
    const f = this.file();
    if (!f) return;
    this.busy.set(true);
    this.error.set(null);
    this.api
      .import(this.data.projectId, f, { ...this.options, dryRun })
      .pipe(finalize(() => this.busy.set(false)))
      .subscribe({
        next: (r) => {
          this.report.set(r);
          if (r.imported) this.ref.close(true);
        },
        error: (err) => this.error.set(errorMessage(err)),
      });
  }

  protected total(r: ImportReport): number {
    return Object.values(r.byLayer).reduce((a, b) => a + b, 0);
  }
}
