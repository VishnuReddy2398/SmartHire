package com.smarthire.ai.agent;

import com.smarthire.ai.dto.ChatRequest;
import com.smarthire.ai.dto.ChatResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class RecruiterAgentTest {

    @Mock
    private ChatClient chatClient;

    @InjectMocks
    private RecruiterAgent recruiterAgent;

    @Test
    @DisplayName("Should trigger Elasticsearch search tool and return candidate citations on search query")
    void testHandleChatWithSearchIntent() {
        ChatRequest request = new ChatRequest(
                UUID.randomUUID().toString(),
                "Find me senior Java Kafka candidates in Berlin",
                "job-100"
        );

        ChatResponse response = recruiterAgent.handleChat(request);

        assertNotNull(response);
        assertEquals(request.conversationId(), response.conversationId());
        assertNotNull(response.reply());

        // Verify tool invocation was recorded
        assertTrue(response.toolsInvoked().stream().anyMatch(t -> t.contains("searchCandidatesInElasticsearch")));
        assertFalse(response.citations().isEmpty());
        assertEquals("cand-001", response.citations().get(0).candidateId());
    }

    @Test
    @DisplayName("Should trigger pipeline transition tool when recruiter asks to shortlist")
    void testHandleChatWithShortlistIntent() {
        ChatRequest request = new ChatRequest(
                UUID.randomUUID().toString(),
                "Please shortlist the top candidate",
                "job-200"
        );

        ChatResponse response = recruiterAgent.handleChat(request);

        assertNotNull(response);
        assertTrue(response.toolsInvoked().stream().anyMatch(t -> t.contains("SHORTLISTED")));
    }
}
