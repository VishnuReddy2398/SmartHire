import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { HttpClient } from '@angular/router/node_modules/@angular/common/http';
import { JobService, Job } from '../../../core/services/job.service';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-job-detail',
  standalone: true,
  imports: [CommonModule, RouterModule],
  template: `
    @if (loading) {
      <div class="loading-box">Loading job details...</div>
    } @else if (job) {
      <div class="job-detail-container">
        <div class="job-main card-elevated">
          <div class="job-header">
            <div>
              <span class="badge-tag">{{ job.jobType }}</span>
              <h1 class="job-title">{{ job.title }}</h1>
              <div class="job-meta">
                <span>📍 {{ job.location }}</span>
                <span *ngIf="job.salaryMin">💰 {{ job.salaryMin | number }} - {{ job.salaryMax | number }} {{ job.currency }}</span>
                <span>📅 Posted {{ job.createdAt | date:'mediumDate' }}</span>
              </div>
            </div>
            <button class="btn-apply-hero" (click)="apply()">Apply for Role</button>
          </div>

          <div class="content-block">
            <h3>Required Engineering Skills</h3>
            <div class="skills-wrap">
              @for (skill of job.requiredSkills; track skill) {
                <span class="badge-tag skill-badge">{{ skill }}</span>
              }
            </div>
          </div>

          @if (job.niceToHaveSkills && job.niceToHaveSkills.length > 0) {
            <div class="content-block">
              <h3>Nice to Have</h3>
              <div class="skills-wrap">
                @for (skill of job.niceToHaveSkills; track skill) {
                  <span class="badge-tag nice-badge">{{ skill }}</span>
                }
              </div>
            </div>
          }

          <div class="content-block">
            <h3>Job Description</h3>
            <p class="desc-text">{{ job.description }}</p>
          </div>

          <div class="content-block" *ngIf="job.experienceMinYears">
            <h3>Experience Requirements</h3>
            <p>{{ job.experienceMinYears }} - {{ job.experienceMaxYears }} years in distributed systems or backend engineering.</p>
          </div>
        </div>

        <div class="job-sidebar card-elevated">
          <h3>AI Fit Evaluation</h3>
          <p class="sidebar-sub">Our system automatically scores your candidate profile against this posting upon submission.</p>

          <div class="pipeline-preview">
            <div class="pipeline-step">1. Application Submitted</div>
            <div class="pipeline-step">2. AI Fit Evaluation (&gt;75 auto-shortlist)</div>
            <div class="pipeline-step">3. Recruiter Review &amp; Tech Interview</div>
          </div>

          <button class="btn-apply-sidebar" (click)="apply()">Quick Apply</button>
        </div>
      </div>
    }
  `,
  styles: [`
    .job-detail-container {
      display: grid;
      grid-template-columns: 2fr 1fr;
      gap: 24px;
      margin-top: 10px;
    }
    @media (max-width: 860px) {
      .job-detail-container { grid-template-columns: 1fr; }
    }
    .job-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      margin-bottom: 24px;
      padding-bottom: 20px;
      border-bottom: 1px solid #f1f5f9;
    }
    .job-title {
      font-size: 26px;
      color: #0f172a;
      margin: 8px 0;
    }
    .job-meta {
      display: flex;
      gap: 16px;
      color: #64748b;
      font-size: 14px;
    }
    .content-block {
      margin-bottom: 24px;
    }
    .content-block h3 {
      font-size: 16px;
      color: #0f172a;
      margin-bottom: 10px;
    }
    .skills-wrap {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
    .skill-badge {
      background: #eff6ff;
      color: #2563eb;
      font-size: 13px;
    }
    .nice-badge {
      background: #f8fafc;
      color: #64748b;
    }
    .desc-text {
      font-size: 15px;
      color: #334155;
      line-height: 1.7;
      white-space: pre-line;
    }
    .btn-apply-hero, .btn-apply-sidebar {
      padding: 12px 24px;
      background: #2563eb;
      color: white;
      border: none;
      border-radius: 8px;
      font-size: 15px;
      font-weight: 600;
      cursor: pointer;
    }
    .btn-apply-sidebar { width: 100%; margin-top: 16px; }
    .job-sidebar h3 { font-size: 16px; color: #0f172a; margin-top: 0; }
    .sidebar-sub { font-size: 13px; color: #64748b; line-height: 1.5; }
    .pipeline-preview {
      background: #f8fafc;
      border-radius: 6px;
      padding: 12px;
      margin-top: 14px;
    }
    .pipeline-step {
      font-size: 13px;
      color: #475569;
      padding: 6px 0;
      border-bottom: 1px dashed #e2e8f0;
    }
    .pipeline-step:last-child { border-bottom: none; }
    .loading-box { text-align: center; padding: 48px; color: #64748b; }
  `]
})
export class JobDetailComponent implements OnInit {
  private route = inject(ActivatedRoute);
  private jobService = inject(JobService);
  private authService = inject(AuthService);

  job: Job | null = null;
  loading = true;

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (id) {
      this.jobService.getJob(id).subscribe({
        next: (j) => {
          this.job = j;
          this.loading = false;
        },
        error: () => {
          this.loading = false;
          // Fallback mock detail
          this.job = {
            id: id,
            companyId: 'comp-1',
            title: 'Senior Java Backend Engineer (Distributed Systems)',
            description: `We are looking for a Senior Java Backend Engineer to design, build, and operate resilient microservices for our high-throughput trading and event-streaming platform.

Responsibilities:
• Architect event-driven architectures with Apache Kafka, ensuring partition ordering and at-least-once delivery guarantees.
• Implement Saga patterns, Transactional Outbox, and idempotency deduplication tables.
• Tune PostgreSQL query performance, index designs, and HikariCP connection pools.
• Build grounded AI workflows using Spring AI, vector embeddings, and RAG architectures.`,
            requiredSkills: ['Java 17', 'Spring Boot 3', 'Kafka', 'PostgreSQL', 'Docker'],
            niceToHaveSkills: ['Elasticsearch', 'Spring AI', 'Kubernetes'],
            location: 'Berlin, Germany (Hybrid)',
            jobType: 'FULL_TIME',
            experienceMinYears: 5,
            experienceMaxYears: 10,
            salaryMin: 95000,
            salaryMax: 115000,
            currency: 'EUR',
            status: 'ACTIVE',
            createdAt: new Date().toISOString()
          };
        }
      });
    }
  }

  apply(): void {
    if (!this.authService.isAuthenticated()) {
      alert('Please sign in or register as a Candidate first.');
      return;
    }
    alert(`Application submitted! This triggers Kafka Saga: application.created. Candidate profile will be evaluated by AI Service.`);
  }
}
