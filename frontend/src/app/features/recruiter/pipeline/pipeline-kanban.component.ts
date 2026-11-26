import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { PipelineService } from '../../../core/services/pipeline.service';

interface CandidateCard {
  id: string;
  candidateName: string;
  headline: string;
  jobTitle: string;
  score: number;
  status: string;
}

@Component({
  selector: 'app-pipeline-kanban',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="kanban-page">
      <div class="kanban-header">
        <div>
          <h2>Recruitment Pipeline Board</h2>
          <p class="subtitle">Real-time candidate progression orchestrated via Kafka Saga state transitions</p>
        </div>
        <div class="saga-badge">⚡ Kafka Saga Active</div>
      </div>

      <div class="kanban-board">
        <!-- APPLIED -->
        <div class="kanban-col">
          <div class="col-header">
            <span class="col-title">Applied</span>
            <span class="col-count">{{ getByStatus('APPLIED').length }}</span>
          </div>
          <div class="col-cards">
            @for (cand of getByStatus('APPLIED'); track cand.id) {
              <div class="kanban-card card-elevated">
                <h4>{{ cand.candidateName }}</h4>
                <div class="cand-headline">{{ cand.headline }}</div>
                <div class="cand-job">For: {{ cand.jobTitle }}</div>
                <div class="score-badge">AI Fit: {{ cand.score }}/100</div>
                <div class="card-actions">
                  <button class="btn-act btn-advance" (click)="move(cand, 'SHORTLISTED')">Shortlist →</button>
                  <button class="btn-act btn-reject" (click)="move(cand, 'REJECTED')">Reject</button>
                </div>
              </div>
            }
          </div>
        </div>

        <!-- SCREENING -->
        <div class="kanban-col">
          <div class="col-header">
            <span class="col-title">Screening</span>
            <span class="col-count">{{ getByStatus('SCREENING').length }}</span>
          </div>
          <div class="col-cards">
            @for (cand of getByStatus('SCREENING'); track cand.id) {
              <div class="kanban-card card-elevated">
                <h4>{{ cand.candidateName }}</h4>
                <div class="cand-headline">{{ cand.headline }}</div>
                <div class="cand-job">For: {{ cand.jobTitle }}</div>
                <div class="score-badge">AI Fit: {{ cand.score }}/100</div>
                <div class="card-actions">
                  <button class="btn-act btn-advance" (click)="move(cand, 'SHORTLISTED')">Shortlist →</button>
                </div>
              </div>
            }
          </div>
        </div>

        <!-- SHORTLISTED -->
        <div class="kanban-col">
          <div class="col-header">
            <span class="col-title">Shortlisted</span>
            <span class="col-count">{{ getByStatus('SHORTLISTED').length }}</span>
          </div>
          <div class="col-cards">
            @for (cand of getByStatus('SHORTLISTED'); track cand.id) {
              <div class="kanban-card card-elevated shortlisted-card">
                <h4>{{ cand.candidateName }}</h4>
                <div class="cand-headline">{{ cand.headline }}</div>
                <div class="cand-job">For: {{ cand.jobTitle }}</div>
                <div class="score-badge score-high">AI Fit: {{ cand.score }}/100</div>
                <div class="card-actions">
                  <button class="btn-act btn-advance" (click)="move(cand, 'INTERVIEW_SCHEDULED')">Schedule Interview →</button>
                </div>
              </div>
            }
          </div>
        </div>

        <!-- INTERVIEW SCHEDULED -->
        <div class="kanban-col">
          <div class="col-header">
            <span class="col-title">Interview</span>
            <span class="col-count">{{ getByStatus('INTERVIEW_SCHEDULED').length }}</span>
          </div>
          <div class="col-cards">
            @for (cand of getByStatus('INTERVIEW_SCHEDULED'); track cand.id) {
              <div class="kanban-card card-elevated">
                <h4>{{ cand.candidateName }}</h4>
                <div class="cand-headline">{{ cand.headline }}</div>
                <div class="cand-job">For: {{ cand.jobTitle }}</div>
                <div class="score-badge score-high">AI Fit: {{ cand.score }}/100</div>
                <div class="card-actions">
                  <button class="btn-act btn-advance" (click)="move(cand, 'OFFER_EXTENDED')">Extend Offer →</button>
                </div>
              </div>
            }
          </div>
        </div>

        <!-- OFFER EXTENDED -->
        <div class="kanban-col">
          <div class="col-header">
            <span class="col-title">Offer</span>
            <span class="col-count">{{ getByStatus('OFFER_EXTENDED').length }}</span>
          </div>
          <div class="col-cards">
            @for (cand of getByStatus('OFFER_EXTENDED'); track cand.id) {
              <div class="kanban-card card-elevated offer-card">
                <h4>{{ cand.candidateName }}</h4>
                <div class="cand-headline">{{ cand.headline }}</div>
                <div class="score-badge score-high">Offer Extended ✉️</div>
                <div class="card-actions">
                  <button class="btn-act btn-hired" (click)="move(cand, 'OFFER_ACCEPTED')">Candidate Hired! 🎉</button>
                </div>
              </div>
            }
          </div>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .kanban-page {
      padding: 10px 0 40px 0;
    }
    .kanban-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      margin-bottom: 24px;
    }
    h2 { margin: 0 0 4px 0; font-size: 24px; color: #0f172a; }
    .subtitle { color: #64748b; font-size: 14px; margin: 0; }
    .saga-badge {
      background: #f0fdf4;
      color: #16a34a;
      border: 1px solid #bbf7d0;
      padding: 4px 12px;
      border-radius: 9999px;
      font-size: 13px;
      font-weight: 600;
    }
    .kanban-board {
      display: grid;
      grid-template-columns: repeat(5, 1fr);
      gap: 16px;
      overflow-x: auto;
      min-height: 540px;
    }
    @media (max-width: 1100px) {
      .kanban-board { grid-template-columns: repeat(5, 260px); }
    }
    .kanban-col {
      background: #f1f5f9;
      border-radius: 8px;
      padding: 12px;
      display: flex;
      flex-direction: column;
    }
    .col-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 12px;
      padding-bottom: 8px;
      border-bottom: 2px solid #e2e8f0;
    }
    .col-title { font-weight: 700; font-size: 14px; color: #334155; }
    .col-count {
      background: #e2e8f0;
      color: #475569;
      padding: 2px 7px;
      border-radius: 10px;
      font-size: 12px;
      font-weight: 600;
    }
    .col-cards {
      display: flex;
      flex-direction: column;
      gap: 10px;
      flex: 1;
    }
    .kanban-card {
      padding: 14px;
      background: white;
      border-radius: 6px;
      border: 1px solid #e2e8f0;
    }
    .shortlisted-card { border-left: 3px solid #2563eb; }
    .offer-card { border-left: 3px solid #16a34a; }
    .kanban-card h4 { margin: 0 0 4px 0; font-size: 15px; color: #0f172a; }
    .cand-headline { font-size: 12px; color: #64748b; line-height: 1.4; margin-bottom: 6px; }
    .cand-job { font-size: 12px; color: #475569; font-weight: 500; margin-bottom: 8px; }
    .score-badge {
      display: inline-block;
      padding: 2px 8px;
      background: #eff6ff;
      color: #2563eb;
      font-size: 11px;
      font-weight: 600;
      border-radius: 4px;
      margin-bottom: 10px;
    }
    .score-high { background: #dcfce7; color: #166534; }
    .card-actions {
      display: flex;
      gap: 6px;
    }
    .btn-act {
      padding: 5px 10px;
      border-radius: 4px;
      font-size: 11px;
      font-weight: 600;
      cursor: pointer;
      border: none;
    }
    .btn-advance { background: #2563eb; color: white; flex: 1; }
    .btn-reject { background: #fef2f2; color: #dc2626; border: 1px solid #fecaca; }
    .btn-hired { background: #16a34a; color: white; width: 100%; }
  `]
})
export class PipelineKanbanComponent implements OnInit {
  private pipelineService = inject(PipelineService);

  candidates: CandidateCard[] = [];
  loading = true;
  errorMessage = '';

  ngOnInit(): void {
    this.loadApplications();
  }

  loadApplications(): void {
    this.loading = true;
    this.errorMessage = '';
    this.pipelineService.getCompanyApplications().subscribe({
      next: (page) => {
        this.candidates = (page.content || []).map(app => ({
          id: app.id,
          candidateName: `Candidate ${app.candidateId.slice(0, 8)}`,
          headline: app.aiMatchReason || 'Awaiting AI match evaluation',
          jobTitle: `Job ${app.jobId.slice(0, 8)}`,
          score: app.aiMatchScore ?? 0,
          status: app.status
        }));
        this.loading = false;
      },
      error: (err) => {
        this.loading = false;
        this.errorMessage = err?.error?.message || 'Unable to load pipeline applications.';
      }
    });
  }

  getByStatus(status: string): CandidateCard[] {
    return this.candidates.filter(c => c.status === status);
  }

  move(cand: CandidateCard, targetStatus: string): void {
    const previousStatus = cand.status;
    this.pipelineService.transitionStatus(cand.id, targetStatus).subscribe({
      next: (updated) => {
        cand.status = updated.status;
      },
      error: (err) => {
        cand.status = previousStatus;
        alert(err?.error?.message || 'Invalid status transition or insufficient permissions.');
      }
    });
  }
}
