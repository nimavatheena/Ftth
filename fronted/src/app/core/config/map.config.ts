import { InjectionToken } from '@angular/core';
import { SatelliteConfig } from '../../features/map/map-engine';

export interface MapConfig {
  satellite: SatelliteConfig;
}

/**
 * Map tile settings. The default satellite source is Esri World Imagery, which requires its
 * attribution and is subject to Esri's terms of use. For production, provide a licensed
 * imagery provider by overriding this token in app.config.ts.
 */
export const MAP_CONFIG = new InjectionToken<MapConfig>('MAP_CONFIG', {
  providedIn: 'root',
  factory: () => ({
    satellite: {
      url: 'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}',
      attributions: 'Imagery © Esri, Maxar, Earthstar Geographics, and the GIS User Community',
      maxZoom: 19,
    },
  }),
});
