import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpClient } from '@angular/common/http';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-candidate-profile',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="profile-container">
      <div class="profile-card card-elevated">
        <div class="profile-header">
          <div>
            <h2>Engineering Candidate Profile</h2>
            <p class="subtitle">Upload your resume PDF to trigger Spring AI automatic skill extraction via Kafka.</p>
          </div>
          <span class="role-badge">Candidate Portal</span>
        </div>

        <!-- RESUME UPLOAD ZONE -->
        <div class="upload-zone" [class.dragging]="isDragging" (dragover)="onDragOver($event)" (dragleave)="onDragLeave($event)" (drop)="onDrop($event)">
          <div class="upload-icon">📄</div>
          <h3>Drag &amp; Drop Resume PDF, DOCX, or DOC or browse</h3>
          <p class="upload-sub">Supports PDF, DOCX, and DOC up to 10MB. Text is parsed and analyzed via Spring AI.</p>
          <input type="file" #fileInput (change)="onFileSelected($event)" accept=".pdf,.docx,.doc" style="display: none;" />
          <button type="button" class="btn-browse" (click)="fileInput.click()">Choose Resume File</button>

          @if (uploading) {
            <div class="upload-status">⏳ Uploading and queuing async AI extraction via Kafka...</div>
          }
          @if (uploadSuccess) {
            <div class="upload-success">✅ {{ uploadSuccess }}</div>
          }
          @if (uploadError) {
            <div class="upload-error">⚠️ {{ uploadError }}</div>
          }
        </div>

        @if (saveSuccess) {
          <div class="upload-success" style="margin-bottom: 16px;">✅ {{ saveSuccess }}</div>
        }
        @if (saveError) {
          <div class="upload-error" style="margin-bottom: 16px;">⚠️ {{ saveError }}</div>
        }

        <!-- PROFILE FORM -->
        <form (ngSubmit)="saveProfile()">
          <div class="form-row">
            <div class="form-group">
              <label>First Name</label>
              <input type="text" [(ngModel)]="firstName" name="firstName" required />
            </div>
            <div class="form-group">
              <label>Last Name</label>
              <input type="text" [(ngModel)]="lastName" name="lastName" required />
            </div>
          </div>

          <div class="form-group">
            <label>Professional Headline</label>
            <input type="text" [(ngModel)]="headline" name="headline" placeholder="e.g. Senior Java Backend Engineer | Spring Boot | Kafka | Distributed Systems" />
          </div>

          <div class="form-group">
            <label>AI-Extracted Skills</label>
            <input type="text" [(ngModel)]="skills" name="skills" placeholder="Java 17, Spring Boot, Kafka, PostgreSQL, Docker, AWS" />
            <small class="hint">Skills automatically enriched by AI Service upon resume upload.</small>
          </div>

          <div class="form-row">
            <div class="form-group">
              <label>Years of Experience</label>
              <input type="number" [(ngModel)]="experienceYears" name="experienceYears" placeholder="5" />
            </div>
            <div class="form-group">
              <label>Current Location</label>
              <input type="text" [(ngModel)]="currentLocation" name="currentLocation" placeholder="India" />
            </div>
          </div>

          <div class="form-group">
            <label>Summary / Bio</label>
            <textarea [(ngModel)]="summary" name="summary" rows="4" placeholder="Brief summary of engineering background and projects..."></textarea>
          </div>

          <div class="form-actions">
            <button type="submit" class="btn-save" [disabled]="saving">
              {{ saving ? 'Saving...' : 'Save Profile' }}
            </button>
          </div>
        </form>
      </div>
    </div>
  `,
  styles: [`
    .profile-container {
      max-width: 800px;
      margin: 20px auto;
    }
    .profile-card { padding: 32px; }
    .profile-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      margin-bottom: 24px;
    }
    h2 { margin: 0 0 6px 0; font-size: 22px; color: #0f172a; }
    .subtitle { color: #64748b; font-size: 14px; margin: 0; }
    .role-badge {
      background: #eff6ff;
      color: #2563eb;
      font-weight: 600;
      padding: 4px 10px;
      border-radius: 6px;
      font-size: 12px;
    }
    .upload-zone {
      border: 2px dashed #cbd5e1;
      border-radius: 10px;
      padding: 30px;
      text-align: center;
      background: #f8fafc;
      margin-bottom: 28px;
      transition: border-color 0.2s;
    }
    .upload-zone.dragging { border-color: #2563eb; background: #eff6ff; }
    .upload-icon { font-size: 36px; margin-bottom: 8px; }
    .upload-zone h3 { margin: 0 0 4px 0; font-size: 16px; color: #0f172a; }
    .upload-sub { font-size: 13px; color: #64748b; margin-bottom: 14px; }
    .btn-browse {
      padding: 8px 18px;
      background: white;
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      font-size: 13px;
      font-weight: 500;
      cursor: pointer;
    }
    .upload-status { margin-top: 12px; font-size: 13px; color: #2563eb; }
    .upload-success { margin-top: 12px; font-size: 13px; color: #16a34a; font-weight: 500; }
    .upload-error { margin-top: 12px; font-size: 13px; color: #dc2626; font-weight: 500; }
    .form-group { margin-bottom: 18px; flex: 1; }
    .form-row { display: flex; gap: 16px; }
    label { display: block; font-size: 13px; font-weight: 500; color: #334155; margin-bottom: 5px; }
    input, textarea {
      width: 100%;
      padding: 10px 12px;
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      font-size: 14px;
      box-sizing: border-box;
      font-family: inherit;
    }
    .hint { font-size: 12px; color: #64748b; margin-top: 4px; display: block; }
    .form-actions { display: flex; justify-content: flex-end; margin-top: 12px; }
    .btn-save {
      padding: 11px 24px;
      background: #2563eb;
      color: white;
      border: none;
      border-radius: 6px;
      font-size: 14px;
      font-weight: 600;
      cursor: pointer;
    }
  `]
})
export class CandidateProfileComponent implements OnInit {
  firstName = '';
  lastName = '';
  headline = '';
  skills = '';
  experienceYears: number | null = null;
  currentLocation = '';
  summary = '';

  isDragging = false;
  uploading = false;
  uploadSuccess = '';
  uploadError = '';
  saveSuccess = '';
  saveError = '';
  saving = false;

  private http = inject(HttpClient);
  private authService = inject(AuthService);

  ngOnInit(): void {
    this.http.get<any>('/api/candidates/profile').subscribe({
      next: (profile) => {
        this.firstName = profile.firstName || '';
        this.lastName = profile.lastName || '';
        this.headline = profile.headline || '';
        this.skills = Array.isArray(profile.skills) ? profile.skills.join(', ') : (profile.skills || '');
        this.experienceYears = profile.experienceYears ?? null;
        this.currentLocation = profile.currentLocation || '';
        this.summary = profile.summary || '';
      },
      error: () => {
        // Profile not yet created for this user
      }
    });
  }

  onDragOver(e: DragEvent): void {
    e.preventDefault();
    this.isDragging = true;
  }

  onDragLeave(e: DragEvent): void {
    e.preventDefault();
    this.isDragging = false;
  }

  onDrop(e: DragEvent): void {
    e.preventDefault();
    this.isDragging = false;
    if (e.dataTransfer && e.dataTransfer.files.length > 0) {
      this.uploadResumeFile(e.dataTransfer.files[0]);
    }
  }

  onFileSelected(e: any): void {
    if (e.target.files && e.target.files.length > 0) {
      this.uploadResumeFile(e.target.files[0]);
    }
  }

  uploadResumeFile(file: File): void {
    this.uploading = true;
    this.uploadSuccess = '';
    this.uploadError = '';

    const formData = new FormData();
    formData.append('file', file);

    this.http.post<any>('/api/candidates/resume/upload', formData).subscribe({
      next: () => {
        this.uploading = false;
        this.uploadSuccess = 'Resume uploaded! Kafka event candidate.resume.uploaded emitted for AI extraction.';
      },
      error: (err) => {
        this.uploading = false;
        this.uploadError = err?.error?.error || err?.error?.message || 'Resume upload failed. Please save your profile first and ensure the file is PDF/DOCX/DOC under 10MB.';
      }
    });
  }

  saveProfile(): void {
    this.saving = true;
    this.saveSuccess = '';
    this.saveError = '';

    const payload = {
      firstName: this.firstName,
      lastName: this.lastName,
      headline: this.headline,
      skills: this.skills ? this.skills.split(',').map(s => s.trim()).filter(Boolean) : [],
      experienceYears: this.experienceYears ?? 0,
      currentLocation: this.currentLocation,
      summary: this.summary
    };

    this.http.post<any>('/api/candidates/profile', payload).subscribe({
      next: () => {
        this.saving = false;
        this.saveSuccess = 'Candidate profile saved successfully!';
      },
      error: (err) => {
        this.saving = false;
        this.saveError = err?.error?.message || 'Failed to save candidate profile.';
      }
    });
  }
}
