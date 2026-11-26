package com.smarthire.gateway.controller;

import com.smarthire.gateway.config.GatewaySecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@WebFluxTest(controllers = FallbackController.class)
@Import(GatewaySecurityConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
        "spring.cloud.gateway.enabled=false"
})
class GatewaySecurityChainTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    @DisplayName("Security FilterChain permits /fallback/ai and attaches HTTP hardening security headers")
    void testFallbackAndSecurityHeaders() {
        webTestClient.get().uri("/fallback/ai")
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
                .expectHeader().valueEquals("X-Frame-Options", "DENY")
                .expectHeader().valueEquals("Referrer-Policy", "strict-origin-when-cross-origin");
    }

    @Test
    @DisplayName("Security FilterChain rejects unauthenticated requests to protected endpoints with 401")
    void testProtectedEndpointRequiresJwt() {
        webTestClient.get().uri("/api/jobs/company")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient.get().uri("/api/auth/me")
                .exchange()
                .expectStatus().isUnauthorized();
    }
}
