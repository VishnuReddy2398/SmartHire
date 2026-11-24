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
          <a routerLink="/jobs" routerLinkActive="active">Browse Jobs</a>
          @if (authService.isAuthenticated()) {
            <a routerLink="/ai-chat" routerLinkActive="active">AI Recruiter Assistant</a>
            <span class="user-greeting">👤 {{ authService.currentUser()?.email }} ({{ authService.getRole() }})</span>
            <button class="btn-logout" (click)="authService.logout()">Logout</button>
          } @else {
            <a routerLink="/login" class="btn-login">Sign In</a>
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
    }
    .nav-container {
      max-width: 1200px;
      margin: 0 auto;
      padding: 0 16px;
      height: 64px;
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .logo {
      text-decoration: none;
      font-weight: 700;
      font-size: 20px;
      color: #0f172a;
    }
    .ai-badge {
      background: linear-gradient(135deg, #2563eb, #7c3aed);
      color: white;
      font-size: 11px;
      padding: 2px 7px;
      border-radius: 4px;
      vertical-align: middle;
    }
    .nav-links {
      display: flex;
      align-items: center;
      gap: 20px;
      font-size: 14px;
      font-weight: 500;
    }
    .nav-links a {
      color: #475569;
      text-decoration: none;
      transition: color 0.2s;
    }
    .nav-links a:hover, .nav-links a.active {
      color: #2563eb;
    }
    .user-greeting {
      color: #64748b;
      font-size: 13px;
    }
    .btn-login {
      background: #2563eb;
      color: white !important;
      padding: 6px 16px;
      border-radius: 6px;
    }
    .btn-logout {
      background: transparent;
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      padding: 6px 12px;
      cursor: pointer;
      font-size: 13px;
    }
  `]
})
export class NavbarComponent {
  authService = inject(AuthService);
}
