import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectChange, MatSelectModule } from '@angular/material/select';
import { MatSlideToggleChange, MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { debounceTime, distinctUntilChanged } from 'rxjs';
import { errorMessage } from '../../core/api/problem';
import { ALL_ROLES, Role, User } from '../../core/auth/auth.models';
import { AuthService } from '../../core/auth/auth.service';
import { UsersService } from './users.service';

/** ADMIN: approve new members, enable/disable accounts and assign roles within the organization. */
@Component({
  selector: 'app-users-page',
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatTableModule,
    MatPaginatorModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    MatChipsModule,
    MatIconModule,
    MatTooltipModule,
    MatProgressBarModule,
    MatSnackBarModule,
  ],
  templateUrl: './users-page.html',
  styleUrl: './users-page.scss',
})
export class UsersPage {
  private readonly users = inject(UsersService);
  private readonly snack = inject(MatSnackBar);
  protected readonly me = inject(AuthService).user;

  protected readonly roles = ALL_ROLES;
  protected readonly columns = ['name', 'roles', 'enabled', 'lastLogin'];
  protected readonly search = new FormControl('', { nonNullable: true });

  protected readonly rows = signal<User[]>([]);
  protected readonly total = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly loading = signal(false);
  /** Ids with a save in progress (controls disabled meanwhile). */
  protected readonly saving = signal<ReadonlySet<string>>(new Set());

  constructor() {
    this.search.valueChanges
      .pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed())
      .subscribe(() => {
        this.pageIndex.set(0);
        this.load();
      });
    this.load();
  }

  protected onPage(e: PageEvent): void {
    this.pageIndex.set(e.pageIndex);
    this.pageSize.set(e.pageSize);
    this.load();
  }

  protected isSelf(u: User): boolean {
    return u.id === this.me()?.id;
  }

  protected toggleEnabled(u: User, e: MatSlideToggleChange): void {
    this.save(u, { enabled: e.checked }, e.checked ? 'Account enabled' : 'Account disabled');
  }

  protected changeRoles(u: User, e: MatSelectChange): void {
    const roles = e.value as Role[];
    if (roles.length === 0) {
      this.snack.open('A user needs at least one role.', 'OK', { duration: 4000 });
      this.load(); // restore the previous selection
      return;
    }
    this.save(u, { roles }, 'Roles updated');
  }

  private save(u: User, change: { enabled?: boolean; roles?: Role[] }, done: string): void {
    this.setSaving(u.id, true);
    this.users.update(u.id, change).subscribe({
      next: (updated) => {
        this.rows.update((rows) => rows.map((r) => (r.id === updated.id ? updated : r)));
        this.setSaving(u.id, false);
        this.snack.open(`${done} for ${updated.fullName}`, undefined, { duration: 3000 });
      },
      error: (err) => {
        this.setSaving(u.id, false);
        this.snack.open(errorMessage(err), 'OK', { duration: 6000 });
        this.load(); // revert the optimistic control state
      },
    });
  }

  private setSaving(id: string, on: boolean): void {
    this.saving.update((s) => {
      const next = new Set(s);
      if (on) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  private load(): void {
    this.loading.set(true);
    this.users.list(this.search.value.trim(), this.pageIndex(), this.pageSize()).subscribe({
      next: (page) => {
        this.rows.set(page.content);
        this.total.set(page.totalElements);
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        this.snack.open(errorMessage(err), 'OK', { duration: 6000 });
      },
    });
  }
}
