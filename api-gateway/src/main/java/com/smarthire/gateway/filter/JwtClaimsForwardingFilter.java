package com.smarthire.gateway.filter;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: GATEWAY OFF-LOADING, ANTI-SPOOFING & CLAIMS PROPAGATION
 * ====================================================================================
 *
 * 1. ANTI-SPOOFING HEADER STRIPPING:
 *    - Strips any client-supplied internal identity headers (X-User-Id, X-User-Email,
 *      X-User-Role, X-Company-Id) before routing downstream.
 *
 * 2. TOKEN BLACKLIST ENFORCEMENT:
 *    - Verifies against Redis ("blacklist:<token>") so logged-out JWTs are rejected immediately.
 *
 * 3. CLAIMS FORWARDING PATTERN:
 *    - Extracts verified JWT claims and injects trusted headers for downstream services.
 * ====================================================================================
 */
@Component
public class JwtClaimsForwardingFilter implements GlobalFilter, Ordered {

    private static final String[] IDENTITY_HEADERS = {
            "X-User-Id", "X-User-Email", "X-User-Role", "X-Company-Id"
    };

    private final ReactiveStringRedisTemplate redisTemplate;

    public JwtClaimsForwardingFilter() {
        this.redisTemplate = null;
    }

    @Autowired
    public JwtClaimsForwardingFilter(@Autowired(required = false) ReactiveStringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        // Strip spoofable internal headers before reading SecurityContext so unauthenticated callers cannot forge identities.
        ServerWebExchange sanitizedExchange = stripIdentityHeaders(exchange);

        return sanitizedExchange.getPrincipal()
                .ofType(JwtAuthenticationToken.class)
                .map(JwtAuthenticationToken::getToken)
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .flatMap(optJwt -> optJwt.isPresent()
                        ? checkBlacklistAndForward(sanitizedExchange, optJwt.get(), chain)
                        : chain.filter(sanitizedExchange));
    }

    private Mono<Void> checkBlacklistAndForward(ServerWebExchange exchange, Jwt jwt, GatewayFilterChain chain) {
        if (redisTemplate == null || jwt.getTokenValue() == null || jwt.getTokenValue().isBlank()) {
            return chain.filter(mutateRequestWithClaims(exchange, jwt));
        }

        // Non-blocking Redis lookup enforces immediate logout revocation while onErrorReturn(false) preserves availability on transient Redis glitches.
        return redisTemplate.hasKey("blacklist:" + jwt.getTokenValue())
                .onErrorReturn(false)
                .flatMap(blacklisted -> {
                    if (Boolean.TRUE.equals(blacklisted)) {
                        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
                        return exchange.getResponse().setComplete();
                    }
                    return chain.filter(mutateRequestWithClaims(exchange, jwt));
                });
    }

    private ServerWebExchange stripIdentityHeaders(ServerWebExchange exchange) {
        ServerHttpRequest sanitizedRequest = exchange.getRequest().mutate()
                .headers(headers -> {
                    for (String header : IDENTITY_HEADERS) {
                        headers.remove(header);
                    }
                })
                .build();
        return exchange.mutate().request(sanitizedRequest).build();
    }

    private ServerWebExchange mutateRequestWithClaims(ServerWebExchange exchange, Jwt jwt) {
        String userId = jwt.getSubject();
        String email = jwt.getClaimAsString("email");
        String role = jwt.getClaimAsString("role");
        String companyId = jwt.getClaimAsString("companyId");

        ServerHttpRequest.Builder builder = exchange.getRequest().mutate();
        if (userId != null) {
            builder.header("X-User-Id", userId);
        }
        if (email != null) {
            builder.header("X-User-Email", email);
        }
        if (role != null) {
            builder.header("X-User-Role", role);
        }
        if (companyId != null) {
            builder.header("X-Company-Id", companyId);
        }

        return exchange.mutate().request(builder.build()).build();
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
