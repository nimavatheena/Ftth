import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../core/api/api.config';
import { Page } from '../../core/api/page';
import { Project, ProjectQuery, ProjectRequest, UserRef } from './project.models';

@Injectable({ providedIn: 'root' })
export class ProjectsService {
  private readonly http = inject(HttpClient);
  private readonly url = `${inject(API_BASE_URL)}/projects`;

  list(query: ProjectQuery): Observable<Page<Project>> {
    let params = new HttpParams()
      .set('page', query.page)
      .set('size', query.size)
      .set('sort', query.sort);
    if (query.q.trim()) params = params.set('q', query.q.trim());
    if (query.status) params = params.set('status', query.status);
    return this.http.get<Page<Project>>(this.url, { params });
  }

  get(id: string): Observable<Project> {
    return this.http.get<Project>(`${this.url}/${id}`);
  }

  create(req: ProjectRequest): Observable<Project> {
    return this.http.post<Project>(this.url, req);
  }

  update(id: string, req: ProjectRequest): Observable<Project> {
    return this.http.put<Project>(`${this.url}/${id}`, req);
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`);
  }

  ownerCandidates(): Observable<UserRef[]> {
    return this.http.get<UserRef[]>(`${this.url}/owner-candidates`);
  }
}
