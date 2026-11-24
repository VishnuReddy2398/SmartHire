package com.smarthire.ai.dto;

import java.util.List;

public record ChatRequest(
        String conversationId,
        String query,
        String jobId
) {}
