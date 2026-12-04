import { Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

export interface ConfirmDeleteData {
  title: string;
  message: string;
  /** The user must type this exactly to enable the delete button. */
  confirmText: string;
}

/** Destructive confirmation: the user types the item's name. Closes with `true` when confirmed. */
@Component({
  selector: 'app-confirm-delete-dialog',
  imports: [MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <p>{{ data.message }}</p>
      <mat-form-field appearance="outline" class="full">
        <mat-label>Type “{{ data.confirmText }}” to confirm</mat-label>
        <input matInput [formControl]="typed" autocomplete="off" cdkFocusInitial />
      </mat-form-field>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>Cancel</button>
      <button mat-flat-button class="danger" [mat-dialog-close]="true" [disabled]="typed.value !== data.confirmText">
        Delete
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    .full { width: 100%; }
    .danger:not([disabled]) {
      --mat-button-filled-container-color: var(--mat-sys-error);
      --mat-button-filled-label-text-color: var(--mat-sys-on-error);
    }
  `,
})
export class ConfirmDeleteDialog {
  protected readonly data = inject<ConfirmDeleteData>(MAT_DIALOG_DATA);
  protected readonly typed = new FormControl('', { nonNullable: true });
}
