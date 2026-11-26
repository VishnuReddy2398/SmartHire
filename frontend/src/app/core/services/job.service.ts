import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface Job {
  id: string;
  companyId: string;
  title: string;
  description: string;
  requiredSkills: string[];
  niceToHaveSkills: string[];
  location: string;
  jobType: string;
  experienceMinYears?: number;
  experienceMaxYears?: number;
  salaryMin?: number;
  salaryMax?: number;
  currency?: string;
  status: string;
  createdAt: string;
}

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  size: number;
  number: number;
}

@Injectable({
  providedIn: 'root'
})
export class JobService {
  private readonly searchUrl = '/api/search/jobs';
  private readonly jobUrl = '/api/jobs';

  constructor(private http: HttpClient) {}

  searchJobs(q?: string, location?: string, skill?: string, page = 0, size = 10): Observable<Page<Job>> {
    let params = new HttpParams()
      .set('page', page.toString())
      .set('size', size.toString());

    if (q) params = params.set('q', q);
    if (location) params = params.set('location', location);
    if (skill) params = params.set('skill', skill);

    return this.http.get<Page<Job>>(this.searchUrl, { params });
  }

  getActiveJobs(page = 0, size = 20): Observable<Page<Job>> {
    const params = new HttpParams()
      .set('page', page.toString())
      .set('size', size.toString());
    return this.http.get<Page<Job>>(this.jobUrl, { params });
  }

  getJob(id: string): Observable<Job> {
    return this.http.get<Job>(`${this.jobUrl}/${id}`);
  }

  createJob(jobData: Partial<Job>): Observable<Job> {
    return this.http.post<Job>(this.jobUrl, jobData);
  }

  publishJob(jobId: string): Observable<Job> {
    return this.http.put<Job>(`${this.jobUrl}/${jobId}/publish`, {});
  }
}
