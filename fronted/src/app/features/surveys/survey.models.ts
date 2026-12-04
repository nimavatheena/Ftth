import { PointGeometry, PolygonGeometry } from '../../core/geo/geojson';
import { Option } from '../map/feature.models';
import { UserRef } from '../projects/project.models';

export type SurveyStatus = 'ASSIGNED' | 'IN_PROGRESS' | 'SUBMITTED' | 'APPROVED' | 'REJECTED';
export type SurveyAction = 'START' | 'SUBMIT' | 'APPROVE' | 'REJECT' | 'REOPEN';

export const SURVEY_STATUSES: Option<SurveyStatus>[] = [
  { value: 'ASSIGNED', label: 'Assigned' },
  { value: 'IN_PROGRESS', label: 'In progress' },
  { value: 'SUBMITTED', label: 'Submitted' },
  { value: 'APPROVED', label: 'Approved' },
  { value: 'REJECTED', label: 'Rejected' },
];

/**
 * Status presentation: icon + label always, color as a third cue.
 * Approved / rejected / submitted use the reserved status colors (good / critical / warning).
 */
export const SURVEY_STATUS_STYLE: Record<SurveyStatus, { icon: string; color: string; label: string }> = {
  ASSIGNED: { icon: 'assignment_ind', color: '#8a8a8a', label: 'Assigned' },
  IN_PROGRESS: { icon: 'directions_walk', color: '#257de0', label: 'In progress' },
  SUBMITTED: { icon: 'hourglass_top', color: '#fbb315', label: 'Submitted' },
  APPROVED: { icon: 'check_circle', color: '#0aac23', label: 'Approved' },
  REJECTED: { icon: 'cancel', color: '#dc3c3d', label: 'Rejected' },
};

export const ACTION_LABELS: Record<SurveyAction, string> = {
  START: 'Start survey',
  SUBMIT: 'Submit for review',
  APPROVE: 'Approve',
  REJECT: 'Reject',
  REOPEN: 'Reopen',
};

export const POLE_CONDITIONS: Option[] = [
  { value: 'GOOD', label: 'Good' },
  { value: 'FAIR', label: 'Fair' },
  { value: 'POOR', label: 'Poor' },
  { value: 'DAMAGED', label: 'Damaged' },
  { value: 'NO_POLE', label: 'No pole' },
];

export const DUCT_AVAILABILITY: Option[] = [
  { value: 'AVAILABLE', label: 'Available' },
  { value: 'PARTIAL', label: 'Partial' },
  { value: 'NONE', label: 'None' },
  { value: 'UNKNOWN', label: 'Unknown' },
];

export const OBSTRUCTIONS: Option[] = [
  { value: 'NONE', label: 'None' },
  { value: 'TREE', label: 'Tree' },
  { value: 'ROAD_CROSSING', label: 'Road crossing' },
  { value: 'RAILWAY', label: 'Railway' },
  { value: 'WATERWAY', label: 'Waterway' },
  { value: 'BUILDING', label: 'Building' },
  { value: 'PERMIT_REQUIRED', label: 'Permit required' },
  { value: 'OTHER', label: 'Other' },
];

export const BUILDING_TYPES: Option[] = [
  { value: 'SDU', label: 'Single dwelling' },
  { value: 'MDU', label: 'Multi dwelling' },
  { value: 'COMMERCIAL', label: 'Commercial' },
  { value: 'INSTITUTIONAL', label: 'Institutional' },
  { value: 'INDUSTRIAL', label: 'Industrial' },
  { value: 'VACANT_LOT', label: 'Vacant lot' },
  { value: 'OTHER', label: 'Other' },
];

export function optionLabel(options: Option[], value: string | null | undefined): string {
  return value ? (options.find((o) => o.value === value)?.label ?? value) : '—';
}

export interface Survey {
  id: string;
  projectId: string;
  projectName: string | null;
  title: string;
  description: string | null;
  assignee: UserRef | null;
  status: SurveyStatus;
  dueDate: string | null;
  overdue: boolean;
  area: PolygonGeometry | null;
  submittedAt: string | null;
  reviewer: UserRef | null;
  reviewedAt: string | null;
  reviewComment: string | null;
  pointCount: number;
  photoCount: number;
  version: number;
  createdAt: string;
  updatedAt: string;
  permissions: { canEdit: boolean; canDelete: boolean; canCapture: boolean; actions: SurveyAction[] };
}

export interface SurveyRequest {
  title: string;
  description: string | null;
  assigneeId: string | null;
  dueDate: string | null;
  area: PolygonGeometry | null;
  version?: number;
}

export interface Photo {
  id: string;
  pointId: string;
  caption: string | null;
  contentType: string;
  sizeBytes: number;
  createdAt: string;
}

export interface PointAttributes {
  gpsAccuracyM: number | null;
  capturedAt: string;
  poleCondition: string | null;
  ductAvailability: string | null;
  obstruction: string | null;
  buildingType: string | null;
  homesCount: number | null;
  remarks: string | null;
}

export interface SurveyPoint {
  type: 'Feature';
  id: string;
  geometry: PointGeometry;
  properties: PointAttributes & { surveyId: string; version?: number; photos: Photo[] };
}

export interface SurveyQuery {
  projectId: string | null;
  status: SurveyStatus | null;
  mine: boolean;
  page: number;
  size: number;
}
