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

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: POLLING OUTBOX PUBLISHER (AT-LEAST-ONCE DELIVERY)
 * ====================================================================================
 * 
 * 1. DECOUPLED EVENT RELAY:
 *    - Purpose: Decouples user HTTP response latency from Kafka broker availability.
 *    - Mechanism: Scheduled at fixed 2-second intervals (@Scheduled(fixedDelay = 2000)),
 *      polls pending outbox records ordered by creation timestamp with pagination (limit 50).
 * 
 * 2. ASYNC ACKNOWLEDGMENT & RE-DRIVE:
 *    - Uses Spring KafkaTemplate asynchronous CompletableFuture callbacks.
 *    - When the broker responds with acknowledgment (ACK), the record is marked `published = true`
 *      with the exact `publishedAt` timestamp.
 *    - If the Kafka broker is temporarily partitioned or unreachable, events remain `published = false`
 *      and are automatically retried on the next scheduled tick.
 * ====================================================================================
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Scheduled(fixedDelay = 2000)
    @Transactional
    public void publishPendingEvents() {
        List<OutboxEvent> pending = outboxEventRepository.findPendingEvents(PageRequest.of(0, 50));
        if (pending.isEmpty()) {
            return;
        }

        for (OutboxEvent event : pending) {
            try {
                kafkaTemplate.send(event.getTopic(), event.getAggregateId().toString(), event.getPayload())
                        .whenComplete((result, ex) -> {
                            if (ex == null) {
                                event.setPublished(true);
                                event.setPublishedAt(Instant.now());
                                outboxEventRepository.save(event);
                                log.debug("Outbox event published to {}: id={}", event.getTopic(), event.getId());
                            } else {
                                log.error("Failed to publish outbox event id={}: {}", event.getId(), ex.getMessage());
                            }
                        });
            } catch (Exception e) {
                log.error("Exception sending event to Kafka: {}", e.getMessage());
            }
        }
    }
}
