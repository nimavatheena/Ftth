import { FormControl, FormGroup } from '@angular/forms';
import { matchFields, passwordPolicy } from './password.validators';

describe('passwordPolicy', () => {
  const check = (v: string) => passwordPolicy(new FormControl(v));

  it('accepts 8+ chars with a letter and a digit', () => {
    expect(check('fiber2026')).toBeNull();
  });

  it('leaves empty values to the required validator', () => {
    expect(check('')).toBeNull();
  });

  it('rejects short, letter-only and digit-only passwords', () => {
    expect(check('ab1')).toHaveProperty('minlength');
    expect(check('onlyletters')).toHaveProperty('letterAndDigit');
    expect(check('12345678')).toHaveProperty('letterAndDigit');
  });

  it('rejects more than 72 characters (bcrypt limit)', () => {
    expect(check('a1'.repeat(37))).toHaveProperty('maxlength');
  });
});

describe('matchFields', () => {
  const form = () =>
    new FormGroup(
      { password: new FormControl('fiber2026'), confirm: new FormControl('') },
      { validators: matchFields('password', 'confirm') },
    );

  it('flags the confirm field on mismatch and clears it when fixed', () => {
    const f = form();
    f.controls.confirm.setValue('different1');
    expect(f.controls.confirm.hasError('mismatch')).toBe(true);

    f.controls.confirm.setValue('fiber2026');
    expect(f.controls.confirm.errors).toBeNull();
  });

  it('re-checks when the original password changes', () => {
    const f = form();
    f.controls.confirm.setValue('fiber2026');
    f.controls.password.setValue('changed123');
    expect(f.controls.confirm.hasError('mismatch')).toBe(true);
  });
});
