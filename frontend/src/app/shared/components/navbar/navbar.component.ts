import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-navbar',
  standalone: true,
  imports: [CommonModule, RouterModule],
  template: `
    <header class="navbar-header">
      <div class="nav-container">
        <a routerLink="/" class="logo">
          <span class="logo-text">SmartHire <span class="ai-badge">AI</span></span>
        </a>
        <nav class="nav-links">
          <a routerLink="/" routerLinkActive="active" [routerLinkActiveOptions]="{exact: true}">Home</a>
          <a routerLink="/jobs" routerLinkActive="active">Browse Jobs</a>

          @if (authService.isAuthenticated()) {
            @if (authService.getRole() === 'RECRUITER' || authService.getRole() === 'COMPANY' || authService.getRole() === 'ADMIN') {
              <a routerLink="/recruiter/pipeline" routerLinkActive="active">Kanban Pipeline</a>
              <a routerLink="/jobs/create" routerLinkActive="active">Post Job</a>
              <a routerLink="/ai-chat" routerLinkActive="active" class="ai-nav-link">
                <span>🤖</span> AI Assistant
              </a>
            }
            @if (authService.getRole() === 'CANDIDATE') {
              <a routerLink="/candidate/profile" routerLinkActive="active">My Profile & CV</a>
            }

            <div class="user-meta">
              <span class="user-role-badge" [class.recruiter]="authService.getRole() === 'RECRUITER'">
                {{ authService.getRole() }}
              </span>
              <span class="user-email" title="{{ authService.currentUser()?.email }}">
                {{ authService.currentUser()?.email }}
              </span>
              <button class="btn-logout" (click)="authService.logout()">Sign Out</button>
            </div>
          } @else {
            <a routerLink="/login" class="btn-login">Sign In</a>
            <a routerLink="/register" class="btn-register">Register</a>
          }
        </nav>
      </div>
    </header>
  `,
  styles: [`
    .navbar-header {
      background: white;
      border-bottom: 1px solid #e2e8f0;
      position: sticky;
      top: 0;
      z-index: 100;
      box-shadow: 0 1px 3px 0 rgba(0, 0, 0, 0.05);
    }
    .nav-container {
      max-width: 1280px;
      margin: 0 auto;
      padding: 0 20px;
      height: 64px;
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .logo {
      text-decoration: none;
      font-weight: 800;
      font-size: 20px;
      color: #0f172a;
      letter-spacing: -0.5px;
    }
    .ai-badge {
      background: linear-gradient(135deg, #2563eb, #7c3aed);
      color: white;
      font-size: 11px;
      padding: 2px 7px;
      border-radius: 4px;
      vertical-align: middle;
      font-weight: 700;
    }
    .nav-links {
      display: flex;
      align-items: center;
      gap: 18px;
      font-size: 14px;
      font-weight: 500;
    }
    .nav-links a {
      color: #475569;
      text-decoration: none;
      transition: color 0.15s;
    }
    .nav-links a:hover, .nav-links a.active {
      color: #2563eb;
      font-weight: 600;
    }
    .ai-nav-link {
      display: flex;
      align-items: center;
      gap: 4px;
      background: #f1f5f9;
      padding: 4px 10px;
      border-radius: 6px;
      color: #3b82f6 !important;
      font-weight: 600 !important;
    }
    .user-meta {
      display: flex;
      align-items: center;
      gap: 10px;
      margin-left: 10px;
      padding-left: 14px;
      border-left: 1px solid #e2e8f0;
    }
    .user-role-badge {
      background: #e0e7ff;
      color: #4338ca;
      font-size: 11px;
      font-weight: 700;
      padding: 2px 8px;
      border-radius: 12px;
    }
    .user-role-badge.recruiter {
      background: #fef3c7;
      color: #92400e;
    }
    .user-email {
      color: #64748b;
      font-size: 13px;
      max-width: 140px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .btn-login {
      color: #2563eb !important;
      font-weight: 600;
    }
    .btn-register {
      background: #2563eb;
      color: white !important;
      padding: 7px 16px;
      border-radius: 6px;
      font-weight: 600;
    }
    .btn-register:hover {
      background: #1d4ed8;
    }
    .btn-logout {
      background: transparent;
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      padding: 5px 12px;
      cursor: pointer;
      font-size: 13px;
      color: #64748b;
      transition: all 0.15s;
    }
    .btn-logout:hover {
      background: #f8fafc;
      color: #0f172a;
    }
  `]
})
export class NavbarComponent {
  authService = inject(AuthService);
}
