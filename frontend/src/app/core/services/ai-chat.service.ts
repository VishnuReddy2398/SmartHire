import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface ChatMessage {
  sender: 'user' | 'ai';
  text: string;
  timestamp: Date;
  tools?: string[];
  citations?: { candidateId: string; candidateName: string; snippet: string }[];
}

export interface ChatResponse {
  conversationId: string;
  reply: string;
  toolsInvoked: string[];
  citations: { candidateId: string; candidateName: string; snippet: string }[];
}

@Injectable({
  providedIn: 'root'
})
export class AiChatService {
  private readonly chatUrl = '/api/ai/chat';

  constructor(private http: HttpClient) {}

  sendMessage(conversationId: string, query: string, jobId?: string): Observable<ChatResponse> {
    return this.http.post<ChatResponse>(this.chatUrl, { conversationId, query, jobId });
  }
}
