import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** Mirrors the backend RegisterRequest rules: 8–72 chars, at least one letter and one digit. */
export const passwordPolicy: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const v = (control.value ?? '') as string;
  if (!v) return null; // `required` reports emptiness
  const errors: ValidationErrors = {};
  if (v.length < 8) errors['minlength'] = { requiredLength: 8 };
  if (v.length > 72) errors['maxlength'] = { requiredLength: 72 };
  if (!/[A-Za-z]/.test(v) || !/\d/.test(v)) errors['letterAndDigit'] = true;
  return Object.keys(errors).length ? errors : null;
};

/**
 * Group validator: marks `confirmKey` with `mismatch` when it differs from `key`.
 * The error is set on the confirm control so it shows under that field.
 */
export function matchFields(key: string, confirmKey: string): ValidatorFn {
  return (group: AbstractControl): ValidationErrors | null => {
    const a = group.get(key);
    const b = group.get(confirmKey);
    if (!a || !b) return null;
    const mismatch = !!b.value && a.value !== b.value;
    const { mismatch: _old, ...rest } = b.errors ?? {};
    if (mismatch) {
      b.setErrors({ ...rest, mismatch: true });
    } else if (_old) {
      b.setErrors(Object.keys(rest).length ? rest : null);
    }
    return null;
  };
}
