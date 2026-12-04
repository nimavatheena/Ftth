import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../api/api.config';

export interface SystemInfo {
  application: string;
  apiVersion: string;
  postgresVersion: string;
  postgisVersion: string;
  schemaVersion: string;
}

@Injectable({ providedIn: 'root' })
export class SystemService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(API_BASE_URL);

  info(): Observable<SystemInfo> {
    return this.http.get<SystemInfo>(`${this.baseUrl}/system/info`);
  }
}
