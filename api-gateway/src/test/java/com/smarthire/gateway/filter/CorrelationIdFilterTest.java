package com.smarthire.gateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    @DisplayName("Should generate new X-Correlation-ID header if not present in request")
    void testGenerateCorrelationIdWhenMissing() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/jobs").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.empty());

        filter.filter(exchange, chain).block();

        HttpHeaders responseHeaders = exchange.getResponse().getHeaders();
        assertTrue(responseHeaders.containsKey(CorrelationIdFilter.CORRELATION_ID_HEADER));
        assertNotNull(responseHeaders.getFirst(CorrelationIdFilter.CORRELATION_ID_HEADER));
        assertEquals(Ordered.HIGHEST_PRECEDENCE, filter.getOrder());
    }

    @Test
    @DisplayName("Should preserve existing X-Correlation-ID header if already provided by caller")
    void testPreserveExistingCorrelationId() {
        String existingId = "trace-uuid-12345";
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/jobs")
                .header(CorrelationIdFilter.CORRELATION_ID_HEADER, existingId)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.empty());

        filter.filter(exchange, chain).block();

        HttpHeaders responseHeaders = exchange.getResponse().getHeaders();
        assertEquals(existingId, responseHeaders.getFirst(CorrelationIdFilter.CORRELATION_ID_HEADER));
    }

    @Test
    @DisplayName("Should sanitize and regenerate X-Correlation-ID if client supplies CRLF or malicious characters")
    void testSanitizeMaliciousCorrelationId() {
        String maliciousId = "trace-uuid-12345\r\nInjected-Header: evil";
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/jobs")
                .header(CorrelationIdFilter.CORRELATION_ID_HEADER, maliciousId)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.empty());

        filter.filter(exchange, chain).block();

        HttpHeaders responseHeaders = exchange.getResponse().getHeaders();
        String generatedId = responseHeaders.getFirst(CorrelationIdFilter.CORRELATION_ID_HEADER);
        assertNotNull(generatedId);
        assertNotEquals(maliciousId, generatedId);
        assertFalse(generatedId.contains("\r"));
        assertFalse(generatedId.contains("\n"));
    }
}
