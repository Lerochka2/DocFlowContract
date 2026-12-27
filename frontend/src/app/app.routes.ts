import { Routes } from '@angular/router';

import { AppShell } from './layout/app-shell';
import { authGuard } from './core/auth/auth.guard';
import { roleGuard } from './core/auth/role.guard';

export const routes: Routes = [
  {
    path: 'login',
    loadComponent: () => import('./pages/login/login').then(m => m.Login)
  },
  {
    path: '',
    component: AppShell,
    canActivate: [authGuard],
    children: [
      {
        path: 'home',
        loadComponent: () => import('./pages/home/home').then(m => m.Home)
      },
      {
        path: 'dashboard',
        loadComponent: () => import('./pages/dashboard/dashboard').then(m => m.Dashboard)
      },
      {
        path: 'documents',
        loadComponent: () => import('./pages/documents/documents').then(m => m.Documents)
      },
      {
        path: 'documents/:id',
        loadComponent: () => import('./pages/document-details/document-details').then(m => m.DocumentDetails)
      },
      {
        path: 'ai-analysis',
        loadComponent: () => import('./pages/ai-analysis/ai-analysis').then(m => m.AiAnalysisWorkspace),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'DOCUMENT_OPERATOR'] }
      },
      {
        path: 'review',
        loadComponent: () => import('./pages/review/review').then(m => m.ReviewQueue),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'DOCUMENT_OPERATOR'] }
      },
      {
        path: 'routing',
        loadComponent: () => import('./pages/routing/routing').then(m => m.RoutingWorkspace),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'LAWYER', 'CONTRACT_MANAGER'] }
      },
      {
        path: 'sed',
        loadComponent: () => import('./pages/sed/sed').then(m => m.SedWorkspace),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'DOCUMENT_OPERATOR'] }
      },
      {
        path: 'users',
        loadComponent: () => import('./pages/users/users').then(m => m.UsersWorkspace),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN'] }
      },
      {
        path: 'access-requests',
        loadComponent: () => import('./pages/access-requests/access-requests').then(m => m.AccessRequestsPage),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN'] }
      },
      {
        path: 'settings',
        loadComponent: () => import('./pages/settings/settings').then(m => m.SettingsWorkspace)
      },
      {
        path: 'profile',
        loadComponent: () => import('./pages/profile/profile').then(m => m.ProfileWorkspace)
      },
      {
        path: '',
        pathMatch: 'full',
        redirectTo: 'home'
      }
    ]
  },
  {
    path: '**',
    redirectTo: 'home'
  }
];
