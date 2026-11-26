package com.smarthire.gateway.controller;

import com.smarthire.gateway.ApiGatewayApplication;
import com.smarthire.gateway.config.GatewaySecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

import java.net.InetSocketAddress;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GatewayComponentsTest {

    @Test
    @DisplayName("FallbackController should return 503 Service Unavailable with circuit breaker message")
    void testAiFallback() {
        FallbackController controller = new FallbackController();
        var response = controller.aiFallback().block();
        assertNotNull(response);
        assertEquals(503, response.getStatusCode().value());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(503, body.get("status"));
        assertTrue(body.get("message").toString().contains("Circuit breaker open"));
    }

    @Test
    @DisplayName("ipKeyResolver should extract client IP from X-Forwarded-For, remoteAddress, or fallback to unknown")
    void testIpKeyResolver() {
        ApiGatewayApplication app = new ApiGatewayApplication();
        var resolver = app.ipKeyResolver();

        MockServerWebExchange forwardedExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/auth/login")
                        .header("X-Forwarded-For", "203.0.113.195, 70.41.3.18")
                        .build()
        );
        assertEquals("203.0.113.195", resolver.resolve(forwardedExchange).block());

        MockServerWebExchange directExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/auth/login")
                        .remoteAddress(new InetSocketAddress("127.0.0.1", 50000))
                        .build()
        );
        assertEquals("127.0.0.1", resolver.resolve(directExchange).block());

        MockServerWebExchange unknownExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/auth/login").build()
        );
        assertEquals("unknown", resolver.resolve(unknownExchange).block());
    }

    @Test
    @DisplayName("GatewaySecurityConfig should build HS256 ReactiveJwtDecoder and reject weak secrets")
    void testReactiveJwtDecoderBean() {
        GatewaySecurityConfig config = new GatewaySecurityConfig();
        ReactiveJwtDecoder decoder = config.reactiveJwtDecoder("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970");
        assertNotNull(decoder);
        assertThrows(IllegalArgumentException.class, () -> config.reactiveJwtDecoder("too-short-secret"));
    }
}
