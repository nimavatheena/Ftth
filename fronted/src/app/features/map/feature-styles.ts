import type { FeatureLike } from 'ol/Feature';
import { Circle, Fill, RegularShape, Stroke, Style, Text } from 'ol/style';
import { MultiPoint } from 'ol/geom';
import type LineString from 'ol/geom/LineString';
import type Polygon from 'ol/geom/Polygon';
import { FeatureStatus, LayerId } from './feature.models';

/** Symbol for a point asset type: shape + color + size (px radius). Shape is the non-color cue. */
export interface AssetSymbol {
  shape: 'square' | 'diamond' | 'triangle' | 'circle';
  color: string;
  radius: number;
}

export const ASSET_SYMBOLS: Record<string, AssetSymbol> = {
  OLT: { shape: 'square', color: '#6a4ce2', radius: 9 },
  FDT: { shape: 'square', color: '#257de0', radius: 7 },
  FAT: { shape: 'triangle', color: '#00a888', radius: 8 },
  SPLITTER: { shape: 'diamond', color: '#f47230', radius: 7 },
  SPLICE_CLOSURE: { shape: 'circle', color: '#e24d8b', radius: 6 },
  HANDHOLE: { shape: 'square', color: '#666666', radius: 5 },
  POLE: { shape: 'circle', color: '#8d6e63', radius: 4 },
  CUSTOMER: { shape: 'circle', color: '#008a17', radius: 4 },
};

/** Same hues as the dashboard's fiber chart: feeder blue, distribution orange, drop aqua. */
export const CABLE_COLORS: Record<string, { color: string; width: number }> = {
  FEEDER: { color: '#257de0', width: 4 },
  DISTRIBUTION: { color: '#f47230', width: 3 },
  DROP: { color: '#00a888', width: 2 },
};

export const DUCT_COLOR = '#a1887f';

export const ZONE_COLORS: Record<string, string> = {
  SERVICE_AREA: '#6a4ce2',
  FDT_ZONE: '#257de0',
  FAT_ZONE: '#00a888',
  SURVEY_AREA: '#d28e05',
};

/** Status is drawn as a line dash (and as fill for points), never by color alone. */
export const STATUS_DASH: Record<FeatureStatus, number[] | undefined> = {
  PLANNED: [8, 6],
  UNDER_CONSTRUCTION: [12, 4, 2, 4],
  BUILT: undefined,
};

const HALO = 'rgba(255, 214, 0, 0.9)';
const SURFACE = '#ffffff';

function rgba(hex: string, a: number): string {
  const n = parseInt(hex.slice(1), 16);
  return `rgba(${(n >> 16) & 255},${(n >> 8) & 255},${n & 255},${a})`;
}

function pointImage(sym: AssetSymbol, status: FeatureStatus, scale = 1) {
  const fill = new Fill({
    color: status === 'BUILT' ? sym.color : status === 'UNDER_CONSTRUCTION' ? rgba(sym.color, 0.45) : SURFACE,
  });
  const stroke = new Stroke({ color: status === 'BUILT' ? SURFACE : sym.color, width: 2 });
  const radius = sym.radius * scale;
  switch (sym.shape) {
    case 'circle':
      return new Circle({ radius, fill, stroke });
    case 'triangle':
      return new RegularShape({ points: 3, radius: radius + 1, angle: 0, fill, stroke });
    case 'diamond':
      return new RegularShape({ points: 4, radius: radius + 1, angle: 0, fill, stroke });
    default:
      return new RegularShape({ points: 4, radius: radius * Math.SQRT2, angle: Math.PI / 4, fill, stroke });
  }
}

const cache = new Map<string, Style[]>();

function cached(key: string, build: () => Style[]): Style[] {
  let s = cache.get(key);
  if (!s) {
    s = build();
    cache.set(key, s);
  }
  return s;
}

/** Labels appear only when zoomed in (resolution in m/px). */
const LABEL_MAX_RESOLUTION = 1.2;

function label(feature: FeatureLike, offsetY: number): Style | null {
  const text = (feature.get('name') ?? feature.get('code')) as string | null;
  if (!text) return null;
  return new Style({
    text: new Text({
      text,
      offsetY,
      font: '500 12px Roboto, sans-serif',
      fill: new Fill({ color: '#191919' }),
      stroke: new Stroke({ color: SURFACE, width: 3 }),
      overflow: true,
    }),
  });
}

/** Style function for the four network layers. */
export function featureStyle(layer: LayerId) {
  return (feature: FeatureLike, resolution: number): Style[] => {
    const status = (feature.get('status') ?? 'PLANNED') as FeatureStatus;
    let styles: Style[];
    switch (layer) {
      case 'assets': {
        const type = feature.get('assetType') as string;
        const sym = ASSET_SYMBOLS[type] ?? ASSET_SYMBOLS['POLE'];
        styles = cached(`a|${type}|${status}`, () => [new Style({ image: pointImage(sym, status) })]);
        if (resolution < LABEL_MAX_RESOLUTION) {
          const l = label(feature, -(sym.radius + 12));
          if (l) styles = [...styles, l];
        }
        return styles;
      }
      case 'cables': {
        const type = feature.get('cableType') as string;
        const c = CABLE_COLORS[type] ?? CABLE_COLORS['DISTRIBUTION'];
        return cached(`c|${type}|${status}`, () => [
          // thin surface casing keeps overlapping lines distinguishable
          new Style({ stroke: new Stroke({ color: SURFACE, width: c.width + 3 }) }),
          new Style({ stroke: new Stroke({ color: c.color, width: c.width, lineDash: STATUS_DASH[status] }) }),
        ]);
      }
      case 'ducts':
        return cached(`d|${status}`, () => [
          new Style({ stroke: new Stroke({ color: rgba(DUCT_COLOR, 0.35), width: 10 }) }),
          new Style({ stroke: new Stroke({ color: DUCT_COLOR, width: 2, lineDash: STATUS_DASH[status] }) }),
        ]);
      case 'zones': {
        const type = feature.get('zoneType') as string;
        const color = ZONE_COLORS[type] ?? ZONE_COLORS['SERVICE_AREA'];
        return cached(`z|${type}|${status}`, () => [
          new Style({
            fill: new Fill({ color: rgba(color, 0.08) }),
            stroke: new Stroke({ color, width: 2, lineDash: STATUS_DASH[status] }),
          }),
        ]);
      }
    }
  };
}

/** Selection highlight: a halo under the normal style plus vertex handles on lines/polygons. */
export function selectedStyle(feature: FeatureLike, resolution: number): Style[] {
  const layer = feature.get('layer') as LayerId;
  const base = featureStyle(layer)(feature, resolution);
  const geom = feature.getGeometry();
  const halo =
    layer === 'assets'
      ? new Style({ image: new Circle({ radius: 14, fill: new Fill({ color: 'rgba(255, 214, 0, 0.35)' }), stroke: new Stroke({ color: HALO, width: 3 }) }) })
      : new Style({ stroke: new Stroke({ color: HALO, width: layer === 'zones' ? 6 : 12 }) });
  const styles = [halo, ...base];
  if (geom && layer !== 'assets') {
    styles.push(
      new Style({
        image: new Circle({ radius: 4, fill: new Fill({ color: SURFACE }), stroke: new Stroke({ color: '#191919', width: 1.5 }) }),
        geometry: () => {
          const coords =
            geom.getType() === 'Polygon'
              ? (geom as Polygon).getCoordinates()[0]
              : (geom as LineString).getCoordinates();
          return new MultiPoint(coords);
        },
      }),
    );
  }
  return styles;
}

/** The project boundary: dashed outline, no fill, never interactive. */
export const boundaryStyle = new Style({
  stroke: new Stroke({ color: '#191919', width: 1.5, lineDash: [4, 6] }),
});

/** Sketch style for measuring. */
export const measureStyle = new Style({
  stroke: new Stroke({ color: '#191919', width: 2, lineDash: [6, 4] }),
  fill: new Fill({ color: 'rgba(25, 25, 25, 0.06)' }),
  image: new Circle({ radius: 4, fill: new Fill({ color: '#191919' }) }),
});

