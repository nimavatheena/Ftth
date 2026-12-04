/** Mirrors the backend's network analysis, nearest-asset and import/export DTOs. */

export interface LossSettings {
  budgetDb: number;
  marginDb: number;
  attenuationDbPerKm: number;
  connectorLossDb: number;
  spliceLossDb: number;
  maxSplit: number;
  maxCascadeLevels: number;
}

export const DEFAULT_LOSS_SETTINGS: LossSettings = {
  budgetDb: 28,
  marginDb: 3,
  attenuationDbPerKm: 0.35,
  connectorLossDb: 0.3,
  spliceLossDb: 0.1,
  maxSplit: 64,
  maxCascadeLevels: 2,
};

/** Common PON power budget classes. */
export const BUDGET_CLASSES = [
  { label: 'GPON B+ (28 dB)', budgetDb: 28 },
  { label: 'GPON C+ (32 dB)', budgetDb: 32 },
  { label: 'XGS-PON N1 (29 dB)', budgetDb: 29 },
  { label: 'XGS-PON N2 (31 dB)', budgetDb: 31 },
];

export type LossStatus = 'PASS' | 'MARGINAL' | 'FAIL';

export interface LossResult {
  fiberLossDb: number;
  splitterLossDb: number;
  connectorLossDb: number;
  spliceLossDb: number;
  totalDb: number;
  headroomDb: number;
  status: LossStatus;
}

export interface CustomerPath {
  assetId: string;
  label: string;
  homes: number;
  oltId: string;
  pathLengthM: number;
  cableCount: number;
  splitters: { id: string; label: string; ratio: string }[];
  totalSplit: string;
  loss: LossResult;
  lon: number;
  lat: number;
}

export type Severity = 'ERROR' | 'WARNING';

export interface Issue {
  severity: Severity;
  code: string;
  message: string;
  layer: 'assets' | 'cables' | null;
  featureId: string | null;
  lon: number;
  lat: number;
}

export interface AnalysisResult {
  settings: LossSettings;
  summary: {
    customers: number;
    connected: number;
    pass: number;
    marginal: number;
    fail: number;
    worstLossDb: number | null;
    errors: number;
    warnings: number;
  };
  customers: CustomerPath[];
  issues: Issue[];
}

export interface Nearby {
  id: string;
  assetType: string;
  name: string | null;
  code: string | null;
  lon: number;
  lat: number;
  distanceM: number;
}

export type ExportFormat = 'geojson' | 'kml' | 'shapefile';

export interface ImportOptions {
  dryRun: boolean;
  defaultAssetType: string | null;
  defaultLineLayer: 'cables' | 'ducts';
  defaultCableType: string | null;
  defaultDuctType: string | null;
  defaultZoneType: string | null;
}

export interface ImportReport {
  format: string;
  featuresRead: number;
  byLayer: Record<string, number>;
  errors: { index: number; name: string | null; message: string }[];
  errorCount: number;
  dryRun: boolean;
  imported: boolean;
}

/** Presentation of loss status: icon + label + reserved status color (never color alone). */
export const LOSS_STATUS_STYLE: Record<LossStatus, { icon: string; label: string; color: string }> = {
  PASS: { icon: 'check_circle', label: 'Pass', color: '#0aac23' },
  MARGINAL: { icon: 'warning', label: 'Low margin', color: '#d28e05' },
  FAIL: { icon: 'error', label: 'Over budget', color: '#dc3c3d' },
};

export const SEVERITY_STYLE: Record<Severity, { icon: string; color: string; label: string }> = {
  ERROR: { icon: 'error', color: '#dc3c3d', label: 'Error' },
  WARNING: { icon: 'warning', color: '#d28e05', label: 'Warning' },
};
