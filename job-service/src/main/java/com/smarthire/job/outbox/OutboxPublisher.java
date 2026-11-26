package com.smarthire.job.outbox;

import com.smarthire.job.entity.OutboxEvent;
import com.smarthire.job.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: POLLING OUTBOX PUBLISHER (AT-LEAST-ONCE DELIVERY)
 * ====================================================================================
 *
 * 1. CONCURRENCY-SAFE POLLING:
 *    - Uses PESSIMISTIC_WRITE + SKIP LOCKED (`findPendingEvents`) so horizontal Kubernetes
 *      replicas never publish the same outbox event concurrently.
 *
 * 2. TRANSACTIONALLY CONSISTENT ACKNOWLEDGMENT:
 *    - Blocks synchronously for Kafka broker ACK (up to 5s) inside the active `@Transactional`
 *      persistence context before setting `published = true`, eliminating detached Hibernate session bugs.
 * ====================================================================================
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    // Poll every 1s in batches of 100 so burst job creations drain quickly while SKIP LOCKED keeps replicas lock-free.
    @Scheduled(fixedDelay = 1000)
    @Transactional
    public void publishPendingEvents() {
        List<OutboxEvent> pending = outboxEventRepository.findPendingEvents(PageRequest.of(0, 100));
        if (pending.isEmpty()) {
            return;
        }

        for (OutboxEvent event : pending) {
            try {
                // Partition by aggregateId so lifecycle events for the same job always arrive in causal order on one Kafka partition.
                kafkaTemplate.send(event.getTopic(), event.getAggregateId().toString(), event.getPayload())
                        .get(5, TimeUnit.SECONDS);
                event.setPublished(true);
                event.setPublishedAt(Instant.now());
                outboxEventRepository.save(event);
                log.debug("Outbox event published to {}: id={}", event.getTopic(), event.getId());
            } catch (Exception e) {
                // Fail fast on broker outages to release PostgreSQL locks and Hikari connections immediately rather than timing out 100x.
                log.error("Failed to publish outbox event id={}: {}", event.getId(), e.getMessage());
                break;
            }
        }
    }
}
