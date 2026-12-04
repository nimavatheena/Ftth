import { BBox } from '../../core/geo/geojson';
import { ProjectStatus } from '../projects/project.models';

export interface Kpis {
  totalProjects: number;
  totalFiberKm: number;
  splitters: number;
  poles: number;
  handholes: number;
  homesPassed: number;
  /** null when there are no surveys yet */
  surveyCompletionPercent: number | null;
}

export interface SurveyWeek {
  weekStart: string;
  created: number;
  submitted: number;
  approved: number;
  rejected: number;
}

export interface RecentProject {
  id: string;
  name: string;
  areaName: string | null;
  status: ProjectStatus;
  updatedAt: string;
}

export interface Activity {
  id: number;
  action: string;
  entityType: string;
  projectId: string | null;
  summary: string | null;
  userName: string | null;
  createdAt: string;
}

export interface ProjectExtent {
  id: string;
  name: string;
  status: ProjectStatus;
  bbox: BBox;
}

export interface DashboardSummary {
  kpis: Kpis;
  projectsByStatus: Record<ProjectStatus, number>;
  assetsByType: Record<string, number>;
  fiberKmByCableType: Record<'FEEDER' | 'DISTRIBUTION' | 'DROP', number>;
  surveysByStatus: Record<string, number>;
  surveyTimeline: SurveyWeek[];
  recentProjects: RecentProject[];
  recentActivity: Activity[];
  projectExtents: ProjectExtent[];
}
