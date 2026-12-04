import { BBox, Geometry } from '../../core/geo/geojson';

export type LayerId = 'assets' | 'cables' | 'ducts' | 'zones';
export type GeometryKind = 'Point' | 'LineString' | 'Polygon';
export type FeatureStatus = 'PLANNED' | 'UNDER_CONSTRUCTION' | 'BUILT';

export interface Option<T extends string = string> {
  value: T;
  label: string;
}

export const ASSET_TYPES: Option[] = [
  { value: 'OLT', label: 'OLT' },
  { value: 'FDT', label: 'FDT (cabinet)' },
  { value: 'FAT', label: 'FDB / FAT' },
  { value: 'SPLITTER', label: 'Splitter' },
  { value: 'SPLICE_CLOSURE', label: 'Splice closure' },
  { value: 'HANDHOLE', label: 'Handhole' },
  { value: 'POLE', label: 'Pole' },
  { value: 'CUSTOMER', label: 'Customer (ONT)' },
];

export const CABLE_TYPES: Option[] = [
  { value: 'FEEDER', label: 'Feeder cable' },
  { value: 'DISTRIBUTION', label: 'Distribution cable' },
  { value: 'DROP', label: 'Drop cable' },
];

export const DUCT_TYPES: Option[] = [
  { value: 'DUCT', label: 'Duct' },
  { value: 'TRENCH', label: 'Trench' },
  { value: 'MICRODUCT', label: 'Microduct' },
  { value: 'CONDUIT', label: 'Conduit' },
];

export const ZONE_TYPES: Option[] = [
  { value: 'SERVICE_AREA', label: 'Service area' },
  { value: 'FDT_ZONE', label: 'FDT coverage zone' },
  { value: 'FAT_ZONE', label: 'FDB / FAT coverage zone' },
  { value: 'SURVEY_AREA', label: 'Survey area' },
];

export const STATUSES: Option<FeatureStatus>[] = [
  { value: 'PLANNED', label: 'Planned' },
  { value: 'UNDER_CONSTRUCTION', label: 'Under construction' },
  { value: 'BUILT', label: 'Built' },
];

export const SPLITTER_RATIOS = ['1:2', '1:4', '1:8', '1:16', '1:32', '1:64', '1:128'];
export const FIBER_TYPES = ['G.652D', 'G.657A1', 'G.657A2'];
export const CORE_COUNTS = [2, 4, 6, 8, 12, 24, 48, 72, 96, 144, 288];
export const INSTALLATIONS: Option[] = [
  { value: 'AERIAL', label: 'Aerial' },
  { value: 'UNDERGROUND', label: 'Underground' },
  { value: 'DUCT', label: 'In duct' },
  { value: 'DIRECT_BURIED', label: 'Direct buried' },
  { value: 'FACADE', label: 'Facade' },
];

export interface LayerDef {
  id: LayerId;
  label: string;
  geometry: GeometryKind;
  /** Property holding the subtype, e.g. assetType. */
  typeKey: string;
  types: Option[];
  /** Singular noun for messages ("asset", "cable"…). */
  noun: string;
}

/** In drawing order: zones at the bottom, assets on top. */
export const LAYERS: LayerDef[] = [
  { id: 'zones', label: 'Zones', geometry: 'Polygon', typeKey: 'zoneType', types: ZONE_TYPES, noun: 'zone' },
  { id: 'ducts', label: 'Ducts & trenches', geometry: 'LineString', typeKey: 'ductType', types: DUCT_TYPES, noun: 'duct' },
  { id: 'cables', label: 'Fiber cables', geometry: 'LineString', typeKey: 'cableType', types: CABLE_TYPES, noun: 'cable' },
  { id: 'assets', label: 'Assets', geometry: 'Point', typeKey: 'assetType', types: ASSET_TYPES, noun: 'asset' },
];

export function layerDef(id: LayerId): LayerDef {
  return LAYERS.find((l) => l.id === id)!;
}

/** GeoJSON properties of a feature as the API sends and accepts them. */
export interface FeatureProps {
  layer: LayerId;
  code: string | null;
  name: string | null;
  status: FeatureStatus;
  notes: string | null;
  /** Present once saved; required for updates. */
  version?: number;
  updatedAt?: string | null;
  lengthM?: number | null;
  areaM2?: number | null;
  [key: string]: unknown;
}

export interface ApiFeature {
  type: 'Feature';
  id: string;
  geometry: Geometry;
  properties: FeatureProps;
}

export interface FeatureCollectionResponse {
  type: 'FeatureCollection';
  features: ApiFeature[];
  truncated: boolean;
}

export interface SearchResult {
  layer: LayerId;
  id: string;
  type: string;
  name: string | null;
  code: string | null;
  center: [number, number];
  bbox: BBox;
}

export interface DrawTool {
  layer: LayerId;
  type: string;
}

export function featureType(props: Pick<FeatureProps, 'layer'> & Record<string, unknown>): string {
  return String(props[layerDef(props.layer).typeKey] ?? '');
}

export function typeLabel(layer: LayerId, type: string): string {
  return layerDef(layer).types.find((t) => t.value === type)?.label ?? type;
}

/** Properties for a feature that has just been drawn. */
export function newFeatureProps(tool: DrawTool): FeatureProps {
  const props: FeatureProps = {
    layer: tool.layer,
    code: null,
    name: null,
    status: 'PLANNED',
    notes: null,
    [layerDef(tool.layer).typeKey]: tool.type,
  };
  if (tool.layer === 'cables') props['fiberType'] = 'G.652D';
  if (tool.layer === 'assets' && tool.type === 'SPLITTER') props['splitterRatio'] = '1:8';
  return props;
}

/** "Pole P-12", "Feeder cable", … for messages and lists. */
export function featureLabel(props: FeatureProps): string {
  const type = typeLabel(props.layer, featureType(props));
  const id = props.name ?? props.code;
  return id ? `${type} ${id}` : type;
}

export function formatLength(m: number): string {
  return m >= 1000 ? `${(m / 1000).toFixed(2)} km` : `${m.toFixed(m < 10 ? 1 : 0)} m`;
}

export function formatArea(m2: number): string {
  return m2 >= 1_000_000 ? `${(m2 / 1_000_000).toFixed(2)} km²` : `${Math.round(m2).toLocaleString()} m²`;
}
