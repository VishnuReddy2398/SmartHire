import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-home',
  standalone: true,
  imports: [CommonModule, RouterModule],
  template: `
    <div class="landing-page">
      <!-- HERO SECTION -->
      <section class="hero-section">
        <div class="hero-content">
          <div class="hero-badge">⚡ Production-Grade Cloud Native Platform</div>
          <h1 class="hero-title">
            Intelligent Recruitment Powered by
            <span class="gradient-text">Microservices &amp; AI</span>
          </h1>
          <p class="hero-subtitle">
            SmartHire AI orchestrates the entire talent acquisition lifecycle: automated resume parsing with free-tier LLMs,
            hybrid Elasticsearch vector search, Kafka-driven Saga pipelines, and RabbitMQ notifications.
          </p>

          <div class="cta-buttons">
            <a routerLink="/jobs" class="btn-primary">Explore Jobs</a>
            <a routerLink="/ai-chat" class="btn-secondary">Launch AI Recruiter Chat</a>
            <a routerLink="/candidate/profile" class="btn-outline">Upload Resume (AI Parse)</a>
          </div>
        </div>

        <div class="stats-card-grid">
          <div class="stat-card card-elevated">
            <div class="stat-number">8</div>
            <div class="stat-label">Spring Boot Microservices</div>
            <div class="stat-sub">Domain-driven bounded contexts</div>
          </div>
          <div class="stat-card card-elevated">
            <div class="stat-number">&lt; 200ms</div>
            <div class="stat-label">p95 Search Latency</div>
            <div class="stat-sub">BM25 + Dense Vector Hybrid</div>
          </div>
          <div class="stat-card card-elevated">
            <div class="stat-number">100%</div>
            <div class="stat-label">Transactional Outbox</div>
            <div class="stat-sub">Zero event loss over Kafka</div>
          </div>
          <div class="stat-card card-elevated">
            <div class="stat-number">$0.00</div>
            <div class="stat-label">AI Development Cost</div>
            <div class="stat-sub">Gemini Flash &amp; OpenRouter free tiers</div>
          </div>
        </div>
      </section>

      <!-- ARCHITECTURE HIGHLIGHTS -->
      <section class="arch-section">
        <h2 class="section-title">Engineered with Production System Design</h2>
        <p class="section-subtitle">A cohesive architecture demonstrating senior distributed systems principles</p>

        <div class="features-grid">
          <div class="feature-card card-elevated">
            <div class="feature-icon">🛡️</div>
            <h3>OAuth2 &amp; JWT Security</h3>
            <p>Dedicated Authorization Server with PKCE, RSA-signed JWT tokens, refresh token rotation with Redis revocation, and method-level RBAC.</p>
          </div>

          <div class="feature-card card-elevated">
            <div class="feature-icon">🔄</div>
            <h3>Kafka Saga Orchestration</h3>
            <p>Distributed recruitment pipeline with Transactional Outbox pattern, inbox deduplication table for idempotency, and retry topics with DLT.</p>
          </div>

          <div class="feature-card card-elevated">
            <div class="feature-icon">🐰</div>
            <h3>RabbitMQ Multi-Exchange</h3>
            <p>Task queues with direct, fanout, and topic exchanges, dead-letter exchange (DLX) routing, and per-message TTL for notifications.</p>
          </div>

          <div class="feature-card card-elevated">
            <div class="feature-icon">🔍</div>
            <h3>Elasticsearch Hybrid Search</h3>
            <p>Full-text keyword relevance (BM25) combined with Qdrant vector similarity for candidate ranking, autocomplete suggesters, and facets.</p>
          </div>

          <div class="feature-card card-elevated">
            <div class="feature-icon">🤖</div>
            <h3>Spring AI RAG &amp; Agents</h3>
            <p>Async resume text extraction via Apache Tika, structured JSON extraction via Gemini 1.5 Flash, and Recruiter Agent tool calling.</p>
          </div>

          <div class="feature-card card-elevated">
            <div class="feature-icon">☸️</div>
            <h3>Kubernetes &amp; Terraform</h3>
            <p>Multi-stage non-root container images, Helm charts with HPA autoscaling and PodDisruptionBudgets, and Terraform modules for AWS.</p>
          </div>
        </div>
      </section>

      <!-- QUICK PORTAL ACCESS -->
      <section class="portals-section">
        <h2 class="section-title">Choose Your Portal</h2>
        <div class="portals-grid">
          <div class="portal-card card-elevated">
            <h3>👤 Candidate Experience</h3>
            <p>Build your engineering profile, upload your resume PDF for instant AI extraction, and track applications in real-time.</p>
            <a routerLink="/candidate/profile" class="portal-link">Open Candidate Profile →</a>
          </div>

          <div class="portal-card card-elevated">
            <h3>🏢 Recruiter &amp; Employer Portal</h3>
            <p>Manage job requisitions, view incoming applicants on a visual Kanban pipeline, and trigger AI match evaluations.</p>
            <div class="portal-links">
              <a routerLink="/jobs/create" class="portal-link">Post a Job →</a>
              <a routerLink="/recruiter/pipeline" class="portal-link">Pipeline Kanban →</a>
            </div>
          </div>
        </div>
      </section>
    </div>
  `,
  styles: [`
    .landing-page {
      padding-bottom: 60px;
    }
    .hero-section {
      text-align: center;
      padding: 40px 0 30px 0;
    }
    .hero-badge {
      display: inline-block;
      padding: 6px 14px;
      background: #e0e7ff;
      color: #3730a3;
      font-size: 13px;
      font-weight: 600;
      border-radius: 9999px;
      margin-bottom: 20px;
    }
    .hero-title {
      font-size: 42px;
      font-weight: 800;
      color: #0f172a;
      line-height: 1.2;
      margin: 0 auto 18px auto;
      max-width: 900px;
    }
    .gradient-text {
      background: linear-gradient(135deg, #2563eb 0%, #7c3aed 100%);
      -webkit-background-clip: text;
      -webkit-text-fill-color: transparent;
    }
    .hero-subtitle {
      font-size: 17px;
      color: #475569;
      max-width: 780px;
      margin: 0 auto 32px auto;
      line-height: 1.6;
    }
    .cta-buttons {
      display: flex;
      justify-content: center;
      gap: 16px;
      margin-bottom: 48px;
      flex-wrap: wrap;
    }
    .btn-primary {
      padding: 13px 28px;
      background: #2563eb;
      color: white;
      text-decoration: none;
      border-radius: 8px;
      font-weight: 600;
      font-size: 15px;
      box-shadow: 0 4px 6px -1px rgb(37 99 235 / 0.3);
    }
    .btn-secondary {
      padding: 13px 24px;
      background: #0f172a;
      color: white;
      text-decoration: none;
      border-radius: 8px;
      font-weight: 600;
      font-size: 15px;
    }
    .btn-outline {
      padding: 13px 24px;
      background: white;
      color: #334155;
      text-decoration: none;
      border-radius: 8px;
      border: 1px solid #cbd5e1;
      font-weight: 600;
      font-size: 15px;
    }
    .stats-card-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
      gap: 18px;
      max-width: 1050px;
      margin: 0 auto;
    }
    .stat-card {
      padding: 24px 20px;
      text-align: center;
    }
    .stat-number {
      font-size: 32px;
      font-weight: 800;
      color: #2563eb;
      margin-bottom: 6px;
    }
    .stat-label {
      font-weight: 600;
      color: #0f172a;
      font-size: 15px;
      margin-bottom: 4px;
    }
    .stat-sub {
      color: #64748b;
      font-size: 13px;
    }
    .arch-section, .portals-section {
      margin-top: 56px;
    }
    .section-title {
      font-size: 28px;
      font-weight: 700;
      color: #0f172a;
      text-align: center;
      margin-bottom: 8px;
    }
    .section-subtitle {
      text-align: center;
      color: #64748b;
      font-size: 15px;
      margin-bottom: 36px;
    }
    .features-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
      gap: 22px;
    }
    .feature-card {
      padding: 24px;
    }
    .feature-icon {
      font-size: 32px;
      margin-bottom: 14px;
    }
    .feature-card h3 {
      font-size: 18px;
      color: #0f172a;
      margin-bottom: 8px;
    }
    .feature-card p {
      font-size: 14px;
      color: #475569;
      line-height: 1.5;
      margin: 0;
    }
    .portals-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 24px;
      max-width: 950px;
      margin: 0 auto;
    }
    @media (max-width: 768px) {
      .portals-grid { grid-template-columns: 1fr; }
    }
    .portal-card {
      padding: 28px;
      display: flex;
      flex-direction: column;
      justify-content: space-between;
    }
    .portal-card h3 {
      font-size: 20px;
      color: #0f172a;
      margin-bottom: 10px;
    }
    .portal-card p {
      color: #475569;
      font-size: 14px;
      line-height: 1.6;
      margin-bottom: 20px;
    }
    .portal-link {
      font-weight: 600;
      color: #2563eb;
      text-decoration: none;
      font-size: 14px;
    }
    .portal-links {
      display: flex;
      gap: 16px;
    }
  `]
})
export class HomeComponent {
  authService = inject(AuthService);
}
