import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../core/api/api.config';
import { Page } from '../../core/api/page';
import { Role, User } from '../../core/auth/auth.models';

export interface UpdateUser {
  enabled?: boolean;
  roles?: Role[];
}

@Injectable({ providedIn: 'root' })
export class UsersService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(API_BASE_URL);

  list(q: string, page: number, size: number): Observable<Page<User>> {
    const params = new HttpParams().set('q', q).set('page', page).set('size', size).set('sort', 'fullName');
    return this.http.get<Page<User>>(`${this.baseUrl}/users`, { params });
  }

  update(id: string, change: UpdateUser): Observable<User> {
    return this.http.patch<User>(`${this.baseUrl}/users/${id}`, change);
  }
}
