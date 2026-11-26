package com.smarthire.gateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JwtClaimsForwardingFilterTest {

    private final JwtClaimsForwardingFilter filter = new JwtClaimsForwardingFilter();

    @Test
    @DisplayName("Should extract JWT claims and forward as headers X-User-Id, X-User-Email, X-User-Role")
    void testForwardJwtClaimsWhenAuthenticated() {
        Jwt jwt = new Jwt(
                "token_val",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "none"),
                Map.of(
                        "sub", "user-uuid-123",
                        "email", "recruiter@company.com",
                        "role", "RECRUITER"
                )
        );

        JwtAuthenticationToken principal = new JwtAuthenticationToken(jwt);

        MockServerHttpRequest request = MockServerHttpRequest.get("/api/jobs").build();
        ServerWebExchange exchange = MockServerWebExchange.from(request)
                .mutate()
                .principal(Mono.just(principal))
                .build();

        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenAnswer(invocation -> {
            ServerWebExchange mutatedExchange = invocation.getArgument(0);
            assertEquals("user-uuid-123", mutatedExchange.getRequest().getHeaders().getFirst("X-User-Id"));
            assertEquals("recruiter@company.com", mutatedExchange.getRequest().getHeaders().getFirst("X-User-Email"));
            assertEquals("RECRUITER", mutatedExchange.getRequest().getHeaders().getFirst("X-User-Role"));
            return Mono.empty();
        });

        filter.filter(exchange, chain).block();

        verify(chain, times(1)).filter(any());
    }

    @Test
    @DisplayName("Should pass request unchanged when unauthenticated")
    void testPassThroughWhenUnauthenticated() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/auth/login").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.empty());

        filter.filter(exchange, chain).block();

        verify(chain, times(1)).filter(exchange);
        assertEquals(0, filter.getOrder() - (org.springframework.core.Ordered.HIGHEST_PRECEDENCE + 10));
    }
}
