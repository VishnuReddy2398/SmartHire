import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { JobService } from '../../../core/services/job.service';

@Component({
  selector: 'app-job-create',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="create-job-wrapper">
      <div class="create-card card-elevated">
        <div class="form-header">
          <h2>Post a New Engineering Requisition</h2>
          <p class="subtitle">Draft your job posting manually or click AI Enrichment to auto-extract required technical skills and seniority.</p>
        </div>

        <form (ngSubmit)="submitJob()">
          <div class="form-group">
            <label>Job Title</label>
            <input type="text" [(ngModel)]="title" name="title" required placeholder="e.g. Senior Java Backend Engineer (Platform &amp; Kafka)" />
          </div>

          <div class="form-row">
            <div class="form-group">
              <label>Location</label>
              <input type="text" [(ngModel)]="location" name="location" required placeholder="e.g. Amsterdam, Netherlands (Hybrid)" />
            </div>

            <div class="form-group">
              <label>Employment Type</label>
              <select [(ngModel)]="jobType" name="jobType">
                <option value="FULL_TIME">Full Time</option>
                <option value="PART_TIME">Part Time</option>
                <option value="CONTRACT">Contract</option>
                <option value="REMOTE">Remote</option>
                <option value="HYBRID">Hybrid</option>
              </select>
            </div>
          </div>

          <div class="form-group">
            <div class="label-row">
              <label>Job Description</label>
              <button type="button" class="btn-ai-enrich" (click)="enrichWithAi()" [disabled]="enriching || !description">
                {{ enriching ? '🤖 Analyzing with Spring AI...' : '✨ Auto-Enrich with AI' }}
              </button>
            </div>
            <textarea [(ngModel)]="description" name="description" rows="6" required placeholder="Describe technical scope, team architecture, microservices stack..."></textarea>
          </div>

          <div class="form-group">
            <label>Required Skills (comma separated)</label>
            <input type="text" [(ngModel)]="skillsInput" name="skillsInput" placeholder="Java 17, Spring Boot, Kafka, PostgreSQL, Docker" />
          </div>

          <div class="form-row">
            <div class="form-group">
              <label>Min Salary (EUR)</label>
              <input type="number" [(ngModel)]="salaryMin" name="salaryMin" placeholder="90000" />
            </div>
            <div class="form-group">
              <label>Max Salary (EUR)</label>
              <input type="number" [(ngModel)]="salaryMax" name="salaryMax" placeholder="120000" />
            </div>
            <div class="form-group">
              <label>Min Experience (Years)</label>
              <input type="number" [(ngModel)]="experienceMinYears" name="experienceMinYears" placeholder="5" />
            </div>
          </div>

          <div class="form-actions">
            <button type="submit" class="btn-submit" [disabled]="submitting">
              {{ submitting ? 'Publishing...' : 'Publish Job (Kafka Outbox)' }}
            </button>
          </div>
        </form>
      </div>
    </div>
  `,
  styles: [`
    .create-job-wrapper {
      max-width: 780px;
      margin: 20px auto;
    }
    .create-card { padding: 32px; }
    .form-header h2 { margin: 0 0 6px 0; font-size: 22px; color: #0f172a; }
    .subtitle { color: #64748b; font-size: 14px; margin-bottom: 24px; }
    .form-group { margin-bottom: 18px; flex: 1; }
    .form-row { display: flex; gap: 16px; }
    .label-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 6px;
    }
    label { font-size: 13px; font-weight: 500; color: #334155; }
    input, select, textarea {
      width: 100%;
      padding: 10px 12px;
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      font-size: 14px;
      box-sizing: border-box;
      font-family: inherit;
    }
    .btn-ai-enrich {
      background: #eff6ff;
      color: #2563eb;
      border: 1px solid #bfdbfe;
      border-radius: 4px;
      padding: 4px 10px;
      font-size: 12px;
      font-weight: 600;
      cursor: pointer;
    }
    .btn-submit {
      padding: 12px 28px;
      background: #2563eb;
      color: white;
      border: none;
      border-radius: 6px;
      font-size: 15px;
      font-weight: 600;
      cursor: pointer;
    }
    .form-actions {
      display: flex;
      justify-content: flex-end;
      margin-top: 10px;
    }
  `]
})
export class JobCreateComponent {
  title = '';
  location = '';
  jobType = 'FULL_TIME';
  description = '';
  skillsInput = '';
  salaryMin?: number;
  salaryMax?: number;
  experienceMinYears?: number;

  enriching = false;
  submitting = false;

  private http = inject(HttpClient);
  private jobService = inject(JobService);
  private router = inject(Router);

  enrichWithAi(): void {
    if (!this.description) return;
    this.enriching = true;

    this.http.post<any>('/api/ai/enrich-jd?title=' + encodeURIComponent(this.title || 'Engineer'), this.description).subscribe({
      next: (res) => {
        this.enriching = false;
        if (res.requiredSkills && res.requiredSkills.length > 0) {
          this.skillsInput = res.requiredSkills.join(', ');
        }
      },
      error: (err) => {
        this.enriching = false;
        alert(err?.error?.message || 'AI enrichment is temporarily unavailable.');
      }
    });
  }

  submitJob(): void {
    if (!this.title || !this.description || !this.location) return;
    this.submitting = true;

    const skills = this.skillsInput ? this.skillsInput.split(',').map(s => s.trim()).filter(Boolean) : ['Java'];

    const payload = {
      title: this.title,
      description: this.description,
      requiredSkills: skills,
      location: this.location,
      jobType: this.jobType,
      salaryMin: this.salaryMin,
      salaryMax: this.salaryMax,
      experienceMinYears: this.experienceMinYears,
      currency: 'EUR'
    };

    this.jobService.createJob(payload).subscribe({
      next: (created) => {
        this.jobService.publishJob(created.id).subscribe({
          next: () => {
            this.submitting = false;
            this.router.navigate(['/jobs']);
          },
          error: () => {
            this.submitting = false;
            this.router.navigate(['/jobs']);
          }
        });
      },
      error: (err) => {
        this.submitting = false;
        alert(err?.error?.message || 'Failed to publish job. Please check your credentials and try again.');
      }
    });
  }
}
