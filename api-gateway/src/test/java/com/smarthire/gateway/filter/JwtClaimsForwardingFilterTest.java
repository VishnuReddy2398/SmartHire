package com.smarthire.gateway.filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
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
    @DisplayName("Should strip spoofed headers, extract JWT claims, and forward verified identity headers")
    void testForwardJwtClaimsWhenAuthenticated() {
        Jwt jwt = new Jwt(
                "token_val",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "HS256"),
                Map.of(
                        "sub", "user-uuid-123",
                        "email", "recruiter@company.com",
                        "role", "RECRUITER",
                        "companyId", "comp-999"
                )
        );

        JwtAuthenticationToken principal = new JwtAuthenticationToken(jwt);

        MockServerHttpRequest request = MockServerHttpRequest.get("/api/jobs")
                .header("X-User-Id", "spoofed-victim-id")
                .header("X-User-Role", "ADMIN")
                .build();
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
            assertEquals("comp-999", mutatedExchange.getRequest().getHeaders().getFirst("X-Company-Id"));
            assertEquals(1, mutatedExchange.getRequest().getHeaders().get("X-User-Id").size());
            return Mono.empty();
        });

        filter.filter(exchange, chain).block();

        verify(chain, times(1)).filter(any());
    }

    @Test
    @DisplayName("Should strip spoofed identity headers even when unauthenticated")
    void testPassThroughWhenUnauthenticated() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/auth/login")
                .header("X-User-Id", "attacker-spoof")
                .header("X-User-Role", "ADMIN")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenAnswer(invocation -> {
            ServerWebExchange sanitized = invocation.getArgument(0);
            assertNull(sanitized.getRequest().getHeaders().getFirst("X-User-Id"));
            assertNull(sanitized.getRequest().getHeaders().getFirst("X-User-Role"));
            return Mono.empty();
        });

        filter.filter(exchange, chain).block();

        verify(chain, times(1)).filter(any());
        assertEquals(0, filter.getOrder() - (org.springframework.core.Ordered.HIGHEST_PRECEDENCE + 10));
    }

    @Test
    @DisplayName("Should reject blacklisted JWT with 401 Unauthorized")
    void testRejectsBlacklistedJwt() {
        ReactiveStringRedisTemplate redisTemplate = mock(ReactiveStringRedisTemplate.class);
        when(redisTemplate.hasKey("blacklist:revoked_token")).thenReturn(Mono.just(true));

        JwtClaimsForwardingFilter redisFilter = new JwtClaimsForwardingFilter(redisTemplate);

        Jwt jwt = new Jwt(
                "revoked_token",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "HS256"),
                Map.of("sub", "user-uuid-123", "role", "CANDIDATE")
        );

        ServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/jobs").build())
                .mutate()
                .principal(Mono.just(new JwtAuthenticationToken(jwt)))
                .build();

        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        redisFilter.filter(exchange, chain).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        verify(chain, never()).filter(any());
    }
}
