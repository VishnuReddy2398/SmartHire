package com.smarthire.job.exception;

import com.smarthire.job.config.KafkaConfig;
import com.smarthire.job.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JobSecurityAndConfigTest {

    @Test
    @DisplayName("GlobalExceptionHandler should map unexpected exceptions to 500 ErrorResponse")
    void testGeneralExceptionHandler() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/jobs");
        var resp = handler.handleGeneral(new RuntimeException("DB pool exhausted"), req);
        assertEquals(500, resp.getStatusCode().value());
        assertNotNull(resp.getBody());
        assertEquals("Internal Server Error", resp.getBody().error());
    }

    @Test
    @DisplayName("SecurityConfig & KafkaConfig should create HS256 JwtDecoder, authority converter, and Kafka topics")
    void testConfigs() {
        SecurityConfig config = new SecurityConfig();
        assertNotNull(config.jwtDecoder("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"));
        Jwt jwt = new Jwt("tok", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("alg", "HS256"), Map.of("sub", "u1", "role", "RECRUITER"));
        var auth = config.jwtAuthenticationConverter().convert(jwt);
        assertNotNull(auth);
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECRUITER")));

        KafkaConfig kafkaConfig = new KafkaConfig();
        org.springframework.test.util.ReflectionTestUtils.setField(kafkaConfig, "jobCreatedTopic", "job.created");
        org.springframework.test.util.ReflectionTestUtils.setField(kafkaConfig, "jobPublishedTopic", "job.published");
        org.springframework.test.util.ReflectionTestUtils.setField(kafkaConfig, "jobClosedTopic", "job.closed");
        assertEquals("job.created", kafkaConfig.jobCreatedTopic().name());
        assertEquals("job.published", kafkaConfig.jobPublishedTopic().name());
        assertEquals("job.closed", kafkaConfig.jobClosedTopic().name());
    }
}
