import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { Page } from './job.service';

export interface ApplicationItem {
  id: string;
  jobId: string;
  candidateId: string;
  companyId: string;
  status: string;
  aiMatchScore?: number;
  aiMatchReason?: string;
  rejectionReason?: string;
  createdAt: string;
  updatedAt: string;
}

@Injectable({
  providedIn: 'root'
})
export class PipelineService {
  private readonly apiUrl = '/api/applications';

  constructor(private http: HttpClient) {}

  applyForJob(jobId: string, companyId: string): Observable<ApplicationItem> {
    return this.http.post<ApplicationItem>(`${this.apiUrl}/apply`, { jobId, companyId });
  }

  getCompanyApplications(page = 0, size = 50): Observable<Page<ApplicationItem>> {
    const params = new HttpParams()
      .set('page', page.toString())
      .set('size', size.toString());
    return this.http.get<Page<ApplicationItem>>(`${this.apiUrl}/company/mine`, { params });
  }

  transitionStatus(applicationId: string, targetStatus: string, reason = 'Updated from pipeline board'): Observable<ApplicationItem> {
    return this.http.put<ApplicationItem>(`${this.apiUrl}/${applicationId}/status`, { targetStatus, reason });
  }
}
