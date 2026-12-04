import { PolygonGeometry } from '../../core/geo/geojson';

export type ProjectStatus = 'PLANNING' | 'DESIGN' | 'IN_PROGRESS' | 'ON_HOLD' | 'COMPLETED' | 'ARCHIVED';

export const PROJECT_STATUSES: readonly ProjectStatus[] = [
  'PLANNING',
  'DESIGN',
  'IN_PROGRESS',
  'ON_HOLD',
  'COMPLETED',
  'ARCHIVED',
];

export interface UserRef {
  id: string;
  fullName: string;
}

export interface Project {
  id: string;
  code: string | null;
  name: string;
  areaName: string | null;
  description: string | null;
  status: ProjectStatus;
  owner: UserRef | null;
  boundary: PolygonGeometry | null;
  version: number;
  createdAt: string;
  updatedAt: string;
  canEdit: boolean;
  canDelete: boolean;
}

export interface ProjectRequest {
  code: string | null;
  name: string;
  areaName: string | null;
  description: string | null;
  status: ProjectStatus;
  ownerId: string | null;
  boundary: PolygonGeometry | null;
  /** Required on update. */
  version?: number;
}

export interface ProjectQuery {
  q: string;
  status: ProjectStatus | null;
  page: number;
  size: number;
  /** e.g. "updatedAt,desc" */
  sort: string;
}
