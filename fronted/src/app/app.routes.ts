import { Routes } from '@angular/router';
import { authGuard, guestGuard, roleGuard } from './core/auth/auth.guards';
import { Shell } from './layout/shell/shell';

const placeholder = () =>
  import('./shared/placeholder-page/placeholder-page').then((m) => m.PlaceholderPage);

export const routes: Routes = [
  {
    path: 'login',
    title: 'Sign in · FTTH Planner',
    canActivate: [guestGuard],
    loadComponent: () => import('./features/auth/login/login').then((m) => m.Login),
  },
  {
    path: 'register',
    title: 'Register · FTTH Planner',
    canActivate: [guestGuard],
    loadComponent: () => import('./features/auth/register/register').then((m) => m.Register),
  },
  {
    path: '',
    component: Shell,
    canActivate: [authGuard],
    canActivateChild: [roleGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      {
        path: 'dashboard',
        title: 'Dashboard · FTTH Planner',
        loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
      },
      {
        path: 'projects',
        title: 'Projects · FTTH Planner',
        loadComponent: () => import('./features/projects/project-list/project-list').then((m) => m.ProjectList),
      },
      {
        path: 'projects/new',
        title: 'New project · FTTH Planner',
        data: { roles: ['ADMIN', 'PLANNER'] },
        loadComponent: () => import('./features/projects/project-form/project-form').then((m) => m.ProjectForm),
      },
      {
        path: 'projects/:id',
        title: 'Project · FTTH Planner',
        loadComponent: () =>
          import('./features/projects/project-detail/project-detail').then((m) => m.ProjectDetail),
      },
      {
        path: 'projects/:id/edit',
        title: 'Edit project · FTTH Planner',
        data: { roles: ['ADMIN', 'PLANNER'] },
        loadComponent: () => import('./features/projects/project-form/project-form').then((m) => m.ProjectForm),
      },
      {
        path: 'map',
        title: 'Map · FTTH Planner',
        loadComponent: () => import('./features/map/map-page').then((m) => m.MapPage),
        // Unsaved feature edits: ask before navigating away.
        canDeactivate: [(c: { canLeave(): boolean }) => c.canLeave()],
      },
      {
        path: 'surveys',
        title: 'Surveys · FTTH Planner',
        loadComponent: () => import('./features/surveys/survey-list/survey-list').then((m) => m.SurveyList),
      },
      {
        path: 'surveys/new',
        title: 'New survey · FTTH Planner',
        data: { roles: ['ADMIN', 'PLANNER'] },
        loadComponent: () => import('./features/surveys/survey-form/survey-form').then((m) => m.SurveyForm),
      },
      {
        path: 'surveys/:id',
        title: 'Survey · FTTH Planner',
        loadComponent: () => import('./features/surveys/survey-detail/survey-detail').then((m) => m.SurveyDetail),
      },
      {
        path: 'surveys/:id/edit',
        title: 'Edit survey · FTTH Planner',
        data: { roles: ['ADMIN', 'PLANNER'] },
        loadComponent: () => import('./features/surveys/survey-form/survey-form').then((m) => m.SurveyForm),
      },
      {
        path: 'surveys/:id/capture',
        title: 'Capture · FTTH Planner',
        loadComponent: () => import('./features/surveys/capture/survey-capture').then((m) => m.SurveyCapture),
      },
      {
        path: 'admin/users',
        title: 'Users · FTTH Planner',
        data: { roles: ['ADMIN'] },
        loadComponent: () => import('./features/users/users-page').then((m) => m.UsersPage),
      },
      {
        path: 'forbidden',
        title: 'Access denied · FTTH Planner',
        loadComponent: placeholder,
        data: {
          heading: 'Access denied',
          icon: 'block',
          message: 'Your role does not allow access to this page. Ask an administrator if you need it.',
        },
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
