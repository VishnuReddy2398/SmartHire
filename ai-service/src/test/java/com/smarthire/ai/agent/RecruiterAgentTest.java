package com.smarthire.ai.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.ai.dto.ChatRequest;
import com.smarthire.ai.dto.ChatResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RecruiterAgentTest {

    @Test
    @DisplayName("Should query search-service over RestClient and ground candidate citations in real Elasticsearch results")
    void testHandleChatWithSearchIntentGroundedInSearchService() {
        ChatClient chatClient = mock(ChatClient.class);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        RecruiterAgent recruiterAgent = new RecruiterAgent(chatClient, restClient, new ObjectMapper(), "http://search-service:8086");

        server.expect(requestTo("http://search-service:8086/api/search/candidates?q=Find+senior+Java+Kafka+candidates&size=5"))
                .andRespond(withSuccess("""
                        {
                          "content": [
                            {
                              "id": "cand-real-101",
                              "firstName": "Elena",
                              "lastName": "Rostova",
                              "headline": "Staff Java Kafka Engineer",
                              "summary": "8 years designing high-throughput Kafka event-driven platforms."
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        ChatRequest request = new ChatRequest(
                UUID.randomUUID().toString(),
                "Find senior Java Kafka candidates",
                "job-100"
        );

        ChatResponse response = recruiterAgent.handleChat(request);

        server.verify();
        assertNotNull(response);
        assertEquals(request.conversationId(), response.conversationId());
        assertTrue(response.toolsInvoked().stream().anyMatch(t -> t.contains("searchCandidatesInElasticsearch")));
        assertEquals(1, response.citations().size());
        assertEquals("cand-real-101", response.citations().get(0).candidateId());
        assertTrue(response.citations().get(0).candidateName().contains("Elena Rostova"));
    }

    @Test
    @DisplayName("Should return transparent empty citations when search-service is unreachable (no fabricated mock data)")
    void testHandleChatWhenSearchServiceUnavailable() {
        ChatClient chatClient = mock(ChatClient.class);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RecruiterAgent recruiterAgent = new RecruiterAgent(chatClient, builder.build(), new ObjectMapper(), "http://search-service:8086");

        server.expect(requestTo("http://search-service:8086/api/search/candidates?q=Find+Java+developers&size=5"))
                .andRespond(withServerError());

        ChatResponse response = recruiterAgent.handleChat(new ChatRequest("conv-2", "Find Java developers", null));

        assertTrue(response.citations().isEmpty(), "Should never fabricate hardcoded mock candidates");
        assertTrue(response.reply().contains("No matching candidates"));
    }

    @Test
    @DisplayName("Should record pipeline transition tool when recruiter asks to shortlist")
    void testHandleChatWithShortlistIntent() {
        ChatClient chatClient = mock(ChatClient.class);
        RecruiterAgent recruiterAgent = new RecruiterAgent(chatClient);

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
