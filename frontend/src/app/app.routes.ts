import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';

export const routes: Routes = [
  {
    path: '',
    redirectTo: 'jobs',
    pathMatch: 'full'
  },
  {
    path: 'jobs',
    loadComponent: () => import('./features/jobs/job-list/job-list.component').then(m => m.JobListComponent)
  },
  {
    path: 'login',
    loadComponent: () => import('./features/auth/login/login.component').then(m => m.LoginComponent)
  },
  {
    path: 'ai-chat',
    loadComponent: () => import('./features/recruiter/ai-chat/ai-chat.component').then(m => m.AiChatComponent),
    canActivate: [authGuard]
  },
  {
    path: '**',
    redirectTo: 'jobs'
  }
];
