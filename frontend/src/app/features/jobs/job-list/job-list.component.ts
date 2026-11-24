import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { JobService, Job } from '../../../core/services/job.service';

@Component({
  selector: 'app-job-list',
  standalone: true,
  imports: [CommonModule, FormsModule],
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

  jobs: Job[] = [];
  loading = false;
  searchQuery = '';
  location = '';

  ngOnInit(): void {
    this.loadJobs();
  }

  loadJobs(): void {
    this.loading = true;
    this.jobService.searchJobs(this.searchQuery, this.location).subscribe({
      next: (res) => {
        this.jobs = res.content || [];
        this.loading = false;
      },
      error: () => {
        this.loading = false;
        // Mock fallback demo items if Elasticsearch service is starting up
        this.jobs = [
          {
            id: '1',
            companyId: 'comp-1',
            title: 'Senior Java Backend Engineer (Distributed Systems)',
            description: 'Looking for a Senior Engineer with 5+ years building event-driven systems using Spring Boot, Kafka, and Kubernetes.',
            requiredSkills: ['Java 17', 'Spring Boot 3', 'Kafka', 'PostgreSQL', 'Docker'],
            niceToHaveSkills: ['Elasticsearch', 'Spring AI'],
            location: 'Berlin, Germany (Hybrid)',
            jobType: 'FULL_TIME',
            salaryMin: 95000,
            salaryMax: 115000,
            currency: 'EUR',
            status: 'ACTIVE',
            createdAt: new Date().toISOString()
          },
          {
            id: '2',
            companyId: 'comp-2',
            title: 'Staff Platform & Microservices Engineer',
            description: 'Architect scalable messaging topologies with Kafka, RabbitMQ, and secure OAuth2 resource servers in financial services.',
            requiredSkills: ['Java', 'Spring Security', 'Kafka', 'RabbitMQ', 'Kubernetes'],
            niceToHaveSkills: ['Terraform', 'AWS'],
            location: 'Amsterdam, Netherlands',
            jobType: 'FULL_TIME',
            salaryMin: 105000,
            salaryMax: 130000,
            currency: 'EUR',
            status: 'ACTIVE',
            createdAt: new Date().toISOString()
          }
        ];
      }
    });
  }

  apply(job: Job): void {
    alert(`Application initiated for "${job.title}". In production this triggers Kafka Saga: application.created!`);
  }
}
