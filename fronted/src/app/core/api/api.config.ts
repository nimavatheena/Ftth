import { InjectionToken } from '@angular/core';

/**
 * Base URL for the REST API. Relative by default: in dev the Angular dev-server
 * proxies /api to the backend (proxy.conf.json); in Docker nginx does the same.
 */
export const API_BASE_URL = new InjectionToken<string>('API_BASE_URL', {
  providedIn: 'root',
  factory: () => '/api/v1',
});
