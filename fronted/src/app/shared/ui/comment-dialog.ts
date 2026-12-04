import { Component, inject } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';

export interface CommentData {
  title: string;
  message?: string;
  label: string;
  confirmLabel: string;
  required: boolean;
}

/** Asks for a comment. Closes with the trimmed text ('' if optional and empty), or undefined on cancel. */
@Component({
  selector: 'app-comment-dialog',
  imports: [MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      @if (data.message) {
        <p>{{ data.message }}</p>
      }
      <mat-form-field appearance="outline" class="full">
        <mat-label>{{ data.label }}</mat-label>
        <textarea matInput [formControl]="text" rows="4" cdkFocusInitial maxlength="2000"></textarea>
        @if (text.hasError('required') && text.touched) {
          <mat-error>Please write a short explanation</mat-error>
        }
      </mat-form-field>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>Cancel</button>
      <button mat-flat-button [mat-dialog-close]="text.value.trim()" [disabled]="text.invalid">{{ data.confirmLabel }}</button>
    </mat-dialog-actions>
  `,
  styles: `.full { width: 100%; min-width: min(420px, 80vw); }`,
})
export class CommentDialog {
  protected readonly data = inject<CommentData>(MAT_DIALOG_DATA);
  protected readonly text = new FormControl('', {
    nonNullable: true,
    validators: this.data.required ? [Validators.required, Validators.pattern(/\S/)] : [],
  });
}
