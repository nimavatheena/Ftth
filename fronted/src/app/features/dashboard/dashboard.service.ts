import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../core/api/api.config';
import { DashboardSummary } from './dashboard.models';

@Injectable({ providedIn: 'root' })
export class DashboardService {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(API_BASE_URL)}/dashboard`;

  /** Organization-wide, or a single project's numbers when projectId is given. */
  summary(projectId?: string): Observable<DashboardSummary> {
    const params = projectId ? new HttpParams().set('projectId', projectId) : undefined;
    return this.http.get<DashboardSummary>(this.url, { params });
  }
}
