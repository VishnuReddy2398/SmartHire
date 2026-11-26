package com.smarthire.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: DISTRIBUTED TRACING & CORRELATION ENRICHMENT
 * ====================================================================================
 * 
 * 1. UNIFIED OBSERVABILITY & LOG AGGREGATION:
 *    - Purpose: Enables correlation of distributed log lines across all 8 microservices
 *      and message queues (Kafka & RabbitMQ) for a single HTTP transaction.
 *    - Mechanism: Inspects incoming HTTP requests for "X-Correlation-ID". If absent or invalid,
 *      generates a secure UUIDv4 and propagates it downstream via mutated request headers.
 * 
 * 2. CRLF INJECTION & LOG SPLITTING DEFENSE:
 *    - Security Check: Verifies incoming header matches ^[a-zA-Z0-9_-]{1,64}$.
 *    - Mitigation: Prevents attackers from injecting newline characters (\r\n) to forge
 *      false log statements or poison HTTP response headers (HTTP Response Splitting).
 * 
 * 3. RESPONSE SYMMETRY:
 *    - Attaches the resolved correlation ID to the HTTP response header so frontend clients
 *      and QA engineers can reference support incidents directly to backend traces.
 * ====================================================================================
 */
@Component
public class CorrelationIdFilter implements GlobalFilter, Ordered {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        List<String> headers = request.getHeaders().get(CORRELATION_ID_HEADER);

        String rawHeader = (headers != null && !headers.isEmpty()) ? headers.get(0) : null;
        String correlationId = (rawHeader != null && rawHeader.matches("^[a-zA-Z0-9_-]{1,64}$"))
                ? rawHeader
                : UUID.randomUUID().toString();

        ServerHttpRequest mutatedRequest = request.mutate()
                .header(CORRELATION_ID_HEADER, correlationId)
                .build();

        exchange.getResponse().getHeaders().add(CORRELATION_ID_HEADER, correlationId);

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
