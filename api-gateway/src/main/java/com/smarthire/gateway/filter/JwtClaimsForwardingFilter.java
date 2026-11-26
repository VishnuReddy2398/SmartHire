package com.smarthire.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: GATEWAY OFF-LOADING & CLAIMS PROPAGATION
 * ====================================================================================
 * 
 * 1. CENTRALIZED CRYPTOGRAPHIC VERIFICATION:
 *    - Purpose: Offloads JWT signature validation and token expiration checks from
 *      downstream business microservices to the API Gateway edge.
 *    - Tradeoff: Downstream microservices don't need to re-verify cryptographic signatures
 *      on every internal hop, reducing CPU consumption and connection pool contention.
 * 
 * 2. CLAIMS FORWARDING PATTERN:
 *    - Mechanism: Extracts verified JWT subject (User ID), email, and granted authority (Role)
 *      from the Reactive Security Context and injects them as trusted internal HTTP headers:
 *        * X-User-Id
 *        * X-User-Email
 *        * X-User-Role
 *    - Downstream Isolation: Microservices receive these headers directly in controller
 *      arguments without parsing bearer tokens manually.
 * ====================================================================================
 */
@Component
public class JwtClaimsForwardingFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return exchange.getPrincipal()
                .filter(principal -> principal instanceof JwtAuthenticationToken)
                .cast(JwtAuthenticationToken.class)
                .map(JwtAuthenticationToken::getToken)
                .map(jwt -> mutateRequestWithClaims(exchange, jwt))
                .defaultIfEmpty(exchange)
                .flatMap(chain::filter);
    }

    private ServerWebExchange mutateRequestWithClaims(ServerWebExchange exchange, Jwt jwt) {
        String userId = jwt.getSubject();
        String email = jwt.getClaimAsString("email");
        String role = jwt.getClaimAsString("role");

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

        return exchange.mutate().request(builder.build()).build();
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
