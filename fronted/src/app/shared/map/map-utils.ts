import OlMap from 'ol/Map';
import View from 'ol/View';
import { defaults as defaultControls, ScaleLine } from 'ol/control';
import { defaults as defaultInteractions } from 'ol/interaction';
import TileLayer from 'ol/layer/Tile';
import OSM from 'ol/source/OSM';
import GeoJSON from 'ol/format/GeoJSON';
import { fromLonLat } from 'ol/proj';
import { Fill, Stroke, Style } from 'ol/style';
import type Geometry from 'ol/geom/Geometry';
import { Geometry as ApiGeometry } from '../../core/geo/geojson';

export const geoJsonFormat = new GeoJSON({ dataProjection: 'EPSG:4326', featureProjection: 'EPSG:3857' });

/** An OSM base map with a scale bar. Wheel zoom can be disabled for maps embedded in scrolling pages. */
export function createBaseMap(target: HTMLElement, opts: { wheelZoom?: boolean } = {}): OlMap {
  return new OlMap({
    target,
    layers: [new TileLayer({ source: new OSM() })],
    controls: defaultControls({ rotate: false }).extend([new ScaleLine()]),
    interactions: defaultInteractions({ mouseWheelZoom: opts.wheelZoom ?? true }),
    view: new View({ center: fromLonLat([0, 20]), zoom: 2, maxZoom: 20 }),
  });
}

/** OL geometry (map projection) -> API GeoJSON (EPSG:4326), coordinates rounded to ~1 cm. */
export function toApiGeometry<T extends ApiGeometry>(geom: Geometry): T {
  const obj = geoJsonFormat.writeGeometryObject(geom, { decimals: 7 }) as unknown as T;
  return obj;
}

/** API GeoJSON (EPSG:4326) -> OL geometry in the map projection. */
export function fromApiGeometry(geom: ApiGeometry): Geometry {
  return geoJsonFormat.readGeometry(geom) as Geometry;
}

/** Reads a CSS custom property (e.g. '--viz-1') so OL canvas styles follow the app's light/dark tokens. */
export function cssVar(name: string, fallback: string): string {
  const v = getComputedStyle(document.documentElement).getPropertyValue(name).trim();
  return v || fallback;
}

/** '#257de0' + alpha -> 'rgba(37,125,224,a)'. Non-hex colors are returned unchanged. */
export function withAlpha(hex: string, alpha: number): string {
  const m = /^#([0-9a-f]{6})$/i.exec(hex);
  if (!m) return hex;
  const n = parseInt(m[1], 16);
  return `rgba(${(n >> 16) & 255},${(n >> 8) & 255},${n & 255},${alpha})`;
}

/** Outline + 10% wash in the series-1 color; thicker when highlighted. */
export function areaStyle(highlight = false): Style {
  const color = cssVar('--viz-1', '#257de0');
  return new Style({
    stroke: new Stroke({ color, width: highlight ? 3 : 2 }),
    fill: new Fill({ color: withAlpha(color, highlight ? 0.22 : 0.1) }),
  });
}
