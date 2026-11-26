import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { roleGuard } from './core/guards/role.guard';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./features/home/home.component').then(m => m.HomeComponent)
  },
  {
    path: 'jobs',
    loadComponent: () => import('./features/jobs/job-list/job-list.component').then(m => m.JobListComponent)
  },
  {
    path: 'jobs/create',
    loadComponent: () => import('./features/jobs/job-create/job-create.component').then(m => m.JobCreateComponent),
    canActivate: [roleGuard(['RECRUITER', 'COMPANY', 'ADMIN'])]
  },
  {
    path: 'jobs/:id',
    loadComponent: () => import('./features/jobs/job-detail/job-detail.component').then(m => m.JobDetailComponent)
  },
  {
    path: 'login',
    loadComponent: () => import('./features/auth/login/login.component').then(m => m.LoginComponent)
  },
  {
    path: 'register',
    loadComponent: () => import('./features/auth/register/register.component').then(m => m.RegisterComponent)
  },
  {
    path: 'candidate/profile',
    loadComponent: () => import('./features/candidate/profile/candidate-profile.component').then(m => m.CandidateProfileComponent),
    canActivate: [roleGuard(['CANDIDATE', 'ADMIN'])]
  },
  {
    path: 'recruiter/pipeline',
    loadComponent: () => import('./features/recruiter/pipeline/pipeline-kanban.component').then(m => m.PipelineKanbanComponent),
    canActivate: [roleGuard(['RECRUITER', 'COMPANY', 'ADMIN'])]
  },
  {
    path: 'ai-chat',
    loadComponent: () => import('./features/recruiter/ai-chat/ai-chat.component').then(m => m.AiChatComponent),
    canActivate: [roleGuard(['RECRUITER', 'COMPANY', 'ADMIN'])]
  },
  {
    path: '**',
    redirectTo: ''
  }
];
