import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterModule } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule],
  template: `
    <div class="register-wrapper">
      <div class="register-card card-elevated">
        <h2>Create your SmartHire Account</h2>
        <p class="subtitle">Join candidates and engineering recruiters on the intelligent hiring platform</p>

        @if (errorMessage) {
          <div class="alert-error">{{ errorMessage }}</div>
        }

        <form (ngSubmit)="onSubmit()">
          <div class="role-selector">
            <label class="role-option" [class.selected]="role === 'CANDIDATE'">
              <input type="radio" name="role" [(ngModel)]="role" value="CANDIDATE" />
              <div class="role-box">
                <span class="role-icon">👤</span>
                <strong>Candidate</strong>
                <small>Apply &amp; track jobs</small>
              </div>
            </label>

            <label class="role-option" [class.selected]="role === 'RECRUITER'">
              <input type="radio" name="role" [(ngModel)]="role" value="RECRUITER" />
              <div class="role-box">
                <span class="role-icon">🏢</span>
                <strong>Recruiter</strong>
                <small>Post jobs &amp; AI screening</small>
              </div>
            </label>
          </div>

          <div class="form-row">
            <div class="form-group">
              <label>First Name</label>
              <input type="text" [(ngModel)]="firstName" name="firstName" required placeholder="Alex" />
            </div>
            <div class="form-group">
              <label>Last Name</label>
              <input type="text" [(ngModel)]="lastName" name="lastName" required placeholder="Doe" />
            </div>
          </div>

          <div class="form-group">
            <label>Email Address</label>
            <input type="email" [(ngModel)]="email" name="email" required placeholder="alex@example.com" />
          </div>

          <div class="form-group">
            <label>Password (min 8 characters)</label>
            <input type="password" [(ngModel)]="password" name="password" required placeholder="••••••••" />
          </div>

          <button type="submit" class="btn-submit" [disabled]="loading">
            {{ loading ? 'Creating Account...' : 'Register' }}
          </button>
        </form>

        <p class="signin-text">
          Already have an account? <a routerLink="/login">Sign In</a>
        </p>
      </div>
    </div>
  `,
  styles: [`
    .register-wrapper {
      display: flex;
      justify-content: center;
      padding: 30px 0;
    }
    .register-card {
      max-width: 480px;
      width: 100%;
      padding: 32px;
    }
    h2 { margin: 0 0 6px 0; font-size: 22px; color: #0f172a; }
    .subtitle { color: #64748b; font-size: 14px; margin-bottom: 22px; }
    .role-selector {
      display: flex;
      gap: 12px;
      margin-bottom: 20px;
    }
    .role-option {
      flex: 1;
      cursor: pointer;
    }
    .role-option input { display: none; }
    .role-box {
      border: 2px solid #e2e8f0;
      border-radius: 8px;
      padding: 12px;
      text-align: center;
      transition: all 0.2s;
    }
    .role-option.selected .role-box {
      border-color: #2563eb;
      background: #eff6ff;
    }
    .role-icon { font-size: 24px; display: block; margin-bottom: 4px; }
    .role-box strong { display: block; font-size: 14px; color: #0f172a; }
    .role-box small { color: #64748b; font-size: 12px; }
    .form-row {
      display: flex;
      gap: 12px;
    }
    .form-group {
      margin-bottom: 16px;
      flex: 1;
    }
    label {
      display: block;
      font-size: 13px;
      font-weight: 500;
      color: #334155;
      margin-bottom: 5px;
    }
    input[type="text"], input[type="email"], input[type="password"] {
      width: 100%;
      padding: 10px 12px;
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      font-size: 14px;
      box-sizing: border-box;
    }
    .btn-submit {
      width: 100%;
      padding: 12px;
      background: #2563eb;
      color: white;
      border: none;
      border-radius: 6px;
      font-size: 15px;
      font-weight: 600;
      cursor: pointer;
      margin-top: 10px;
    }
    .btn-submit:disabled { background: #93c5fd; cursor: not-allowed; }
    .alert-error {
      background: #fef2f2;
      border: 1px solid #fecaca;
      color: #dc2626;
      padding: 10px 14px;
      border-radius: 6px;
      font-size: 13px;
      margin-bottom: 16px;
    }
    .signin-text {
      text-align: center;
      margin-top: 18px;
      font-size: 14px;
      color: #64748b;
    }
    .signin-text a { color: #2563eb; text-decoration: none; font-weight: 500; }
  `]
})
export class RegisterComponent {
  email = '';
  password = '';
  firstName = '';
  lastName = '';
  role = 'CANDIDATE';
  loading = false;
  errorMessage = '';

  private http = inject(HttpClient);
  private router = inject(Router);

  onSubmit(): void {
    if (!this.email || !this.password || !this.firstName || !this.lastName) return;
    this.loading = true;
    this.errorMessage = '';

    const payload = {
      email: this.email,
      password: this.password,
      firstName: this.firstName,
      lastName: this.lastName,
      role: this.role
    };

    this.http.post<any>('/api/auth/register', payload).subscribe({
      next: (res) => {
        this.loading = false;
        localStorage.setItem('access_token', res.accessToken);
        localStorage.setItem('refresh_token', res.refreshToken);
        localStorage.setItem('user', JSON.stringify(res));
        this.router.navigate(['/jobs']);
      },
      error: (err) => {
        this.loading = false;
        this.errorMessage = err.error?.message || 'Registration failed. Email may already exist.';
      }
    });
  }
}
