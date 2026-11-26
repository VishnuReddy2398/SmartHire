package com.smarthire.pipeline.repository;

import com.smarthire.pipeline.entity.Application;
import com.smarthire.pipeline.entity.ApplicationStatus;
import com.smarthire.pipeline.entity.OutboxEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@TestPropertySource(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:pipelinedb;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
})
class PipelineOutboxJpaIntegrationTest {

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Test
    @DisplayName("CR-017 Integration: Real JPA enforces unique (jobId, candidateId) and OutboxEventRepository filters pending events")
    void testJpaConstraintsAndPendingOutboxQuery() {
        UUID jobId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        Application saved = applicationRepository.saveAndFlush(Application.builder()
                .jobId(jobId)
                .candidateId(candidateId)
                .companyId(companyId)
                .candidateEmail("ada@dev.io")
                .status(ApplicationStatus.APPLIED)
                .build());
        assertNotNull(saved.getId());

        assertThrows(DataIntegrityViolationException.class, () ->
                applicationRepository.saveAndFlush(Application.builder()
                        .jobId(jobId)
                        .candidateId(candidateId)
                        .companyId(companyId)
                        .status(ApplicationStatus.APPLIED)
                        .build()));

        OutboxEvent pending = outboxEventRepository.saveAndFlush(OutboxEvent.builder()
                .aggregateId(saved.getId())
                .aggregateType("Application")
                .eventType("application.created")
                .topic("application.created")
                .payload("{\"status\":\"APPLIED\"}")
                .published(false)
                .build());

        outboxEventRepository.saveAndFlush(OutboxEvent.builder()
                .aggregateId(saved.getId())
                .aggregateType("Application")
                .eventType("application.shortlisted")
                .topic("application.shortlisted")
                .payload("{}")
                .published(true)
                .build());

        List<OutboxEvent> results = outboxEventRepository.findPendingEvents(PageRequest.of(0, 10));
        assertEquals(1, results.size());
        assertEquals(pending.getId(), results.get(0).getId());
    }
}
