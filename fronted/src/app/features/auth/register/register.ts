import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { errorMessage, problemOf } from '../../../core/api/problem';
import { AuthService } from '../../../core/auth/auth.service';
import { matchFields, passwordPolicy } from '../password.validators';

/** Backend field name -> form control name, where they differ. */
const SERVER_FIELD: Record<string, string> = { passwordConfirmed: 'confirmPassword' };

@Component({
  selector: 'app-register',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
  ],
  templateUrl: './register.html',
  styleUrl: './register.scss',
})
export class Register {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly form = inject(NonNullableFormBuilder).group(
    {
      fullName: ['', [Validators.required, Validators.maxLength(120)]],
      email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]],
      organization: ['', [Validators.required, Validators.maxLength(150)]],
      password: ['', [Validators.required, passwordPolicy]],
      confirmPassword: ['', Validators.required],
    },
    { validators: matchFields('password', 'confirmPassword') },
  );

  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);
  /** Set when the account joined an existing organization and awaits approval. */
  protected readonly pendingMessage = signal<string | null>(null);
  protected readonly hidePassword = signal(true);

  protected submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.error.set(null);
    this.submitting.set(true);
    const v = this.form.getRawValue();
    this.auth
      .register({ ...v, fullName: v.fullName.trim(), email: v.email.trim(), organization: v.organization.trim() })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: (res) => {
          if (res.status === 'ACTIVE') {
            void this.router.navigateByUrl('/dashboard');
          } else {
            this.pendingMessage.set(res.message);
          }
        },
        error: (err) => this.showServerErrors(err),
      });
  }

  private showServerErrors(err: unknown): void {
    const problem = problemOf(err);
    if (problem?.status === 409) {
      this.form.controls.email.setErrors({ server: problem.detail });
      return;
    }
    let mappedAny = false;
    for (const [field, message] of Object.entries(problem?.errors ?? {})) {
      const control = this.form.get(SERVER_FIELD[field] ?? field);
      if (control) {
        control.setErrors({ server: message });
        control.markAsTouched();
        mappedAny = true;
      }
    }
    if (!mappedAny) this.error.set(errorMessage(err));
  }
}
