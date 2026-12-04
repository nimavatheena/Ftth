import { Injectable, signal } from '@angular/core';

export interface GpsFix {
  lon: number;
  lat: number;
  /** 95%-ish radius in metres, as reported by the device. */
  accuracy: number;
  timestamp: number;
}

export type GpsState =
  | { kind: 'idle' }
  | { kind: 'searching' }
  | { kind: 'fix'; fix: GpsFix }
  | { kind: 'error'; message: string };

/**
 * Wraps the browser Geolocation API as a signal. Works only on HTTPS (or localhost) and
 * after the user grants permission.
 */
@Injectable({ providedIn: 'root' })
export class GeolocationService {
  readonly state = signal<GpsState>({ kind: 'idle' });
  private watchId: number | null = null;
  private users = 0;

  get supported(): boolean {
    return typeof navigator !== 'undefined' && 'geolocation' in navigator;
  }

  /** Starts watching (reference-counted). Call {@link stop} when done. */
  start(): void {
    this.users++;
    if (this.watchId !== null || !this.supported) {
      if (!this.supported) this.state.set({ kind: 'error', message: 'This browser has no location support.' });
      return;
    }
    this.state.set({ kind: 'searching' });
    this.watchId = navigator.geolocation.watchPosition(
      (p) =>
        this.state.set({
          kind: 'fix',
          fix: { lon: p.coords.longitude, lat: p.coords.latitude, accuracy: p.coords.accuracy, timestamp: p.timestamp },
        }),
      (err) => this.state.set({ kind: 'error', message: GeolocationService.describe(err) }),
      { enableHighAccuracy: true, maximumAge: 5_000, timeout: 30_000 },
    );
  }

  stop(): void {
    this.users = Math.max(0, this.users - 1);
    if (this.users === 0 && this.watchId !== null) {
      navigator.geolocation.clearWatch(this.watchId);
      this.watchId = null;
      this.state.set({ kind: 'idle' });
    }
  }

  static describe(err: GeolocationPositionError): string {
    switch (err.code) {
      case err.PERMISSION_DENIED:
        return 'Location permission was denied. Allow it in the browser settings, or place points on the map.';
      case err.POSITION_UNAVAILABLE:
        return 'No GPS signal. Move to open sky, or place points on the map.';
      default:
        return 'Still waiting for a GPS fix…';
    }
  }
}
