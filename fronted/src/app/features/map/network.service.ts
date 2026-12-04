import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';
import { API_BASE_URL } from '../../core/api/api.config';
import { BBox, Geometry } from '../../core/geo/geojson';
import { ApiFeature, FeatureCollectionResponse, FeatureProps, LayerId, SearchResult } from './feature.models';
import {
  AnalysisResult,
  ExportFormat,
  ImportOptions,
  ImportReport,
  LossSettings,
  Nearby,
} from './network-logic.models';

/** /api/v1/projects/{id}/{assets|cables|ducts|zones} — GeoJSON in EPSG:4326. */
@Injectable({ providedIn: 'root' })
export class NetworkService {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);

  private url(projectId: string, layer: LayerId, id?: string): string {
    return `${this.base}/projects/${projectId}/${layer}${id ? `/${id}` : ''}`;
  }

  /** Features overlapping the bbox (rounded outward to ~1 m so map jitter doesn't defeat caching). */
  list(projectId: string, layer: LayerId, bbox: BBox): Observable<FeatureCollectionResponse> {
    const [a, b, c, d] = bbox;
    const r = (v: number, up: boolean) => (up ? Math.ceil(v * 1e5) : Math.floor(v * 1e5)) / 1e5;
    const params = new HttpParams().set('bbox', [r(a, false), r(b, false), r(c, true), r(d, true)].join(','));
    return this.http.get<FeatureCollectionResponse>(this.url(projectId, layer), { params });
  }

  get(projectId: string, layer: LayerId, id: string): Observable<ApiFeature> {
    return this.http.get<ApiFeature>(this.url(projectId, layer, id));
  }

  create(projectId: string, layer: LayerId, geometry: Geometry, properties: FeatureProps): Observable<ApiFeature> {
    return this.http.post<ApiFeature>(this.url(projectId, layer), { type: 'Feature', geometry, properties });
  }

  update(
    projectId: string,
    layer: LayerId,
    id: string,
    geometry: Geometry,
    properties: FeatureProps,
  ): Observable<ApiFeature> {
    return this.http.put<ApiFeature>(this.url(projectId, layer, id), { type: 'Feature', geometry, properties });
  }

  delete(projectId: string, layer: LayerId, id: string): Observable<void> {
    return this.http.delete<void>(this.url(projectId, layer, id));
  }

  search(projectId: string, q: string): Observable<SearchResult[]> {
    return this.http.get<SearchResult[]>(`${this.base}/projects/${projectId}/features/search`, {
      params: new HttpParams().set('q', q),
    });
  }

  // ---------------------------------------------------------------- network logic

  analysis(projectId: string, s: LossSettings): Observable<AnalysisResult> {
    let params = new HttpParams();
    for (const [k, v] of Object.entries(s)) params = params.set(k, String(v));
    return this.http.get<AnalysisResult>(`${this.base}/projects/${projectId}/network/analysis`, { params });
  }

  nearest(projectId: string, lon: number, lat: number, types: string[], exclude?: string, limit = 3): Observable<Nearby[]> {
    let params = new HttpParams().set('lon', lon).set('lat', lat).set('limit', limit);
    types.forEach((t) => (params = params.append('types', t)));
    if (exclude) params = params.set('exclude', exclude);
    return this.http.get<Nearby[]>(`${this.base}/projects/${projectId}/network/nearest`, { params });
  }

  // ---------------------------------------------------------------- import / export

  /** Downloads through HttpClient (so the auth header is sent) and returns the file with the server's name. */
  export(projectId: string, format: ExportFormat): Observable<{ blob: Blob; fileName: string }> {
    return this.http
      .get(`${this.base}/projects/${projectId}/export`, {
        params: new HttpParams().set('format', format),
        responseType: 'blob',
        observe: 'response',
      })
      .pipe(
        map((res) => ({
          blob: res.body!,
          fileName: fileNameFrom(res.headers.get('Content-Disposition')) ?? `network.${format === 'shapefile' ? 'zip' : format}`,
        })),
      );
  }

  import(projectId: string, file: File, o: ImportOptions): Observable<ImportReport> {
    const form = new FormData();
    form.append('file', file, file.name);
    let params = new HttpParams().set('dryRun', o.dryRun).set('defaultLineLayer', o.defaultLineLayer);
    if (o.defaultAssetType) params = params.set('defaultAssetType', o.defaultAssetType);
    if (o.defaultCableType) params = params.set('defaultCableType', o.defaultCableType);
    if (o.defaultDuctType) params = params.set('defaultDuctType', o.defaultDuctType);
    if (o.defaultZoneType) params = params.set('defaultZoneType', o.defaultZoneType);
    return this.http.post<ImportReport>(`${this.base}/projects/${projectId}/import`, form, { params });
  }
}

/** filename="x.kml" / filename*=UTF-8''x.kml from a Content-Disposition header. */
export function fileNameFrom(header: string | null): string | null {
  if (!header) return null;
  const star = /filename\*=(?:UTF-8'')?([^;]+)/i.exec(header);
  if (star) return decodeURIComponent(star[1].trim().replace(/^"|"$/g, ''));
  const plain = /filename="?([^";]+)"?/i.exec(header);
  return plain ? plain[1].trim() : null;
}

/** Saves a blob through a temporary link. */
export function saveBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
