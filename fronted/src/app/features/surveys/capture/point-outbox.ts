import { Injectable, signal } from '@angular/core';
import { PointGeometry } from '../../../core/geo/geojson';
import { PointAttributes } from '../survey.models';

export interface PendingPoint {
  surveyId: string;
  pointId: string;
  geometry: PointGeometry;
  properties: PointAttributes;
  queuedAt: number;
}

const KEY = 'ftth.survey.outbox';

/**
 * Points captured without a connection, kept on the device until they can be sent.
 * Safe to resend: the server upserts by the device-generated point id.
 * (Photos need a connection; they're not queued.)
 */
@Injectable({ providedIn: 'root' })
export class PointOutbox {
  readonly items = signal<PendingPoint[]>(this.read());

  forSurvey(surveyId: string): PendingPoint[] {
    return this.items().filter((p) => p.surveyId === surveyId);
  }

  put(p: PendingPoint): void {
    this.write([...this.items().filter((x) => x.pointId !== p.pointId), p]);
  }

  remove(pointId: string): void {
    this.write(this.items().filter((x) => x.pointId !== pointId));
  }

  private read(): PendingPoint[] {
    try {
      return JSON.parse(localStorage.getItem(KEY) ?? '[]') as PendingPoint[];
    } catch {
      return [];
    }
  }

  private write(items: PendingPoint[]): void {
    this.items.set(items);
    try {
      localStorage.setItem(KEY, JSON.stringify(items));
    } catch {
      /* storage full / disabled: the queue lives only in memory */
    }
  }
}
