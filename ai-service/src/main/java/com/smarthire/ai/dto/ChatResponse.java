package com.smarthire.ai.dto;

import java.util.List;

public record ChatResponse(
        String conversationId,
        String reply,
        List<String> toolsInvoked,
        List<CandidateCitation> citations
) {
    public record CandidateCitation(String candidateId, String candidateName, String snippet) {}
}
