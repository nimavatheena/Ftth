import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../core/api/api.config';
import { Page } from '../../core/api/page';
import { BBox, PointGeometry } from '../../core/geo/geojson';
import { UserRef } from '../projects/project.models';
import {
  Photo,
  PointAttributes,
  Survey,
  SurveyAction,
  SurveyPoint,
  SurveyQuery,
  SurveyRequest,
} from './survey.models';

@Injectable({ providedIn: 'root' })
export class SurveysService {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);

  list(q: SurveyQuery): Observable<Page<Survey>> {
    let params = new HttpParams().set('page', q.page).set('size', q.size).set('mine', q.mine);
    if (q.projectId) params = params.set('projectId', q.projectId);
    if (q.status) params = params.set('status', q.status);
    return this.http.get<Page<Survey>>(`${this.base}/surveys`, { params });
  }

  get(id: string): Observable<Survey> {
    return this.http.get<Survey>(`${this.base}/surveys/${id}`);
  }

  create(projectId: string, req: SurveyRequest): Observable<Survey> {
    return this.http.post<Survey>(`${this.base}/projects/${projectId}/surveys`, req);
  }

  update(id: string, req: SurveyRequest): Observable<Survey> {
    return this.http.put<Survey>(`${this.base}/surveys/${id}`, req);
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/surveys/${id}`);
  }

  transition(id: string, action: SurveyAction, comment?: string): Observable<Survey> {
    return this.http.post<Survey>(`${this.base}/surveys/${id}/transitions`, { action, comment });
  }

  assigneeCandidates(): Observable<UserRef[]> {
    return this.http.get<UserRef[]>(`${this.base}/surveys/assignee-candidates`);
  }

  points(id: string): Observable<{ features: SurveyPoint[] }> {
    return this.http.get<{ features: SurveyPoint[] }>(`${this.base}/surveys/${id}/points`);
  }

  /** Idempotent: the point id is generated on the device. */
  savePoint(surveyId: string, pointId: string, geometry: PointGeometry, properties: PointAttributes): Observable<SurveyPoint> {
    return this.http.put<SurveyPoint>(`${this.base}/surveys/${surveyId}/points/${pointId}`, {
      type: 'Feature',
      geometry,
      properties,
    });
  }

  deletePoint(surveyId: string, pointId: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/surveys/${surveyId}/points/${pointId}`);
  }

  uploadPhoto(surveyId: string, pointId: string, file: Blob, fileName: string, caption?: string): Observable<Photo> {
    const form = new FormData();
    form.append('file', file, fileName);
    if (caption) form.append('caption', caption);
    return this.http.post<Photo>(`${this.base}/surveys/${surveyId}/points/${pointId}/photos`, form);
  }

  photoBlob(surveyId: string, photoId: string): Observable<Blob> {
    return this.http.get(`${this.base}/surveys/${surveyId}/photos/${photoId}`, { responseType: 'blob' });
  }

  deletePhoto(surveyId: string, photoId: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/surveys/${surveyId}/photos/${photoId}`);
  }

  /** Survey points of a project for the network map overlay. */
  projectPoints(projectId: string, bbox: BBox): Observable<{ features: unknown[]; truncated: boolean }> {
    const params = new HttpParams().set('bbox', bbox.map((v) => v.toFixed(5)).join(','));
    return this.http.get<{ features: unknown[]; truncated: boolean }>(`${this.base}/projects/${projectId}/survey-points`, { params });
  }
}
