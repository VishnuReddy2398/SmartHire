import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterModule } from '@angular/router';
import { JobService, Job } from '../../../core/services/job.service';
import { PipelineService } from '../../../core/services/pipeline.service';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-job-list',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule],
  template: `
    <div class="jobs-page">
      <div class="hero-banner">
        <h1>Engineering Roles in Europe &amp; Global Tech Hubs</h1>
        <p>Real-time index powered by Elasticsearch and Spring AI semantic matching</p>
      </div>

      <div class="search-bar-card card-elevated">
        <div class="search-inputs">
          <input type="text" [(ngModel)]="searchQuery" (keyup.enter)="loadJobs()" placeholder="Search title, skills (e.g. Java, Kafka, Spring Boot)..." />
          <input type="text" [(ngModel)]="location" (keyup.enter)="loadJobs()" placeholder="Location (Germany, Netherlands, Remote)..." />
          <button (click)="loadJobs()" class="btn-search">Search Jobs</button>
        </div>
      </div>

      @if (feedbackMessage) {
        <div class="empty-state" style="padding: 12px; margin-bottom: 16px; background: #eff6ff; color: #1e40af; border-radius: 6px;">
          {{ feedbackMessage }}
        </div>
      }
      @if (errorMessage) {
        <div class="empty-state" style="padding: 16px; margin-bottom: 16px; background: #fef2f2; color: #b91c1c; border-radius: 6px;">
          {{ errorMessage }}
        </div>
      }

      @if (loading) {
        <div class="loading-state">Searching jobs across indexed repositories...</div>
      } @else if (jobs.length === 0) {
        <div class="empty-state">No jobs found matching your criteria. Try broader keywords.</div>
      } @else {
        <div class="job-grid">
          @for (job of jobs; track job.id) {
            <div class="job-card card-elevated">
              <div class="job-header">
                <div>
                  <h3 class="job-title">{{ job.title }}</h3>
                  <div class="job-meta">📍 {{ job.location }} &nbsp;•&nbsp; 💼 {{ job.jobType }}</div>
                </div>
                <span class="status-badge">{{ job.status }}</span>
              </div>

              <p class="job-desc">{{ job.description | slice:0:180 }}...</p>

              <div class="skills-chips">
                @for (skill of job.requiredSkills; track skill) {
                  <span class="badge-tag">{{ skill }}</span>
                }
              </div>

              <div class="job-footer">
                <span class="salary-range" *ngIf="job.salaryMin">
                  💰 {{ job.salaryMin | number }} - {{ job.salaryMax | number }} {{ job.currency }}
                </span>
                <button class="btn-apply" (click)="apply(job)">Apply Now</button>
              </div>
            </div>
          }
        </div>
      }
    </div>
  `,
  styles: [`
    .hero-banner {
      text-align: center;
      margin-bottom: 24px;
    }
    .hero-banner h1 {
      font-size: 28px;
      color: #0f172a;
      margin-bottom: 6px;
    }
    .hero-banner p {
      color: #64748b;
      font-size: 15px;
    }
    .search-bar-card {
      margin-bottom: 24px;
    }
    .search-inputs {
      display: flex;
      gap: 12px;
    }
    .search-inputs input {
      flex: 1;
      padding: 12px 14px;
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      font-size: 14px;
    }
    .btn-search {
      padding: 12px 24px;
      background: #2563eb;
      color: white;
      border: none;
      border-radius: 6px;
      font-weight: 600;
      cursor: pointer;
    }
    .job-grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(360px, 1fr));
      gap: 20px;
    }
    .job-card {
      display: flex;
      flex-direction: column;
      justify-content: space-between;
      transition: transform 0.2s, box-shadow 0.2s;
    }
    .job-card:hover {
      transform: translateY(-2px);
      box-shadow: 0 4px 6px -1px rgb(0 0 0 / 0.1), 0 2px 4px -2px rgb(0 0 0 / 0.1);
    }
    .job-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      margin-bottom: 10px;
    }
    .job-title {
      font-size: 18px;
      color: #0f172a;
      margin: 0 0 4px 0;
    }
    .job-meta {
      font-size: 13px;
      color: #64748b;
    }
    .status-badge {
      background: #dcfce7;
      color: #166534;
      font-size: 11px;
      font-weight: 600;
      padding: 2px 8px;
      border-radius: 12px;
    }
    .job-desc {
      font-size: 14px;
      color: #475569;
      line-height: 1.5;
      margin-bottom: 14px;
    }
    .skills-chips {
      margin-bottom: 16px;
    }
    .job-footer {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding-top: 12px;
      border-top: 1px solid #f1f5f9;
    }
    .salary-range {
      font-weight: 600;
      font-size: 14px;
      color: #0f172a;
    }
    .btn-apply {
      padding: 8px 16px;
      background: #0f172a;
      color: white;
      border: none;
      border-radius: 6px;
      font-size: 13px;
      font-weight: 500;
      cursor: pointer;
    }
    .loading-state, .empty-state {
      text-align: center;
      padding: 48px;
      color: #64748b;
      font-size: 15px;
    }
  `]
})
export class JobListComponent implements OnInit {
  private jobService = inject(JobService);
  private pipelineService = inject(PipelineService);
  private authService = inject(AuthService);
  private router = inject(Router);

  jobs: Job[] = [];
  loading = false;
  searchQuery = '';
  location = '';
  errorMessage = '';
  feedbackMessage = '';

  ngOnInit(): void {
    this.loadJobs();
  }

  loadJobs(): void {
    this.loading = true;
    this.errorMessage = '';
    this.jobService.searchJobs(this.searchQuery, this.location).subscribe({
      next: (res) => {
        this.jobs = res.content || [];
        this.loading = false;
      },
      error: () => {
        this.jobService.getActiveJobs().subscribe({
          next: (res) => {
            this.jobs = res.content || [];
            this.loading = false;
          },
          error: (err) => {
            this.loading = false;
            this.jobs = [];
            this.errorMessage = err?.error?.message || 'Unable to reach job search services right now.';
          }
        });
      }
    });
  }

  apply(job: Job): void {
    if (!this.authService.isAuthenticated()) {
      this.router.navigate(['/login'], { queryParams: { returnUrl: `/jobs/${job.id}` } });
      return;
    }
    this.errorMessage = '';
    this.feedbackMessage = '';
    this.pipelineService.applyForJob(job.id, job.companyId).subscribe({
      next: () => {
        this.feedbackMessage = `Application submitted for "${job.title}". AI fit scoring is running via Kafka.`;
      },
      error: (err) => {
        this.errorMessage = err?.error?.message || 'Failed to submit application.';
      }
    });
  }
}
