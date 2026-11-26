package com.smarthire.job.outbox;

import com.smarthire.job.entity.OutboxEvent;
import com.smarthire.job.repository.OutboxEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @InjectMocks
    private OutboxPublisher outboxPublisher;

    @Test
    @DisplayName("Should poll pending outbox events, publish to Kafka topic, and mark published=true")
    void testPublishPendingEventsSuccess() {
        UUID eventId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();

        OutboxEvent event = OutboxEvent.builder()
                .id(eventId)
                .aggregateType("Job")
                .aggregateId(jobId)
                .eventType("JOB_CREATED")
                .topic("job.created")
                .payload("{\"title\":\"Java Lead\"}")
                .published(false)
                .build();

        when(outboxEventRepository.findPendingEvents(any(Pageable.class))).thenReturn(List.of(event));

        CompletableFuture<SendResult<String, String>> future = CompletableFuture.completedFuture(mock(SendResult.class));
        when(kafkaTemplate.send(eq("job.created"), eq(jobId.toString()), anyString())).thenReturn(future);

        outboxPublisher.publishPendingEvents();

        verify(kafkaTemplate, times(1)).send("job.created", jobId.toString(), "{\"title\":\"Java Lead\"}");
        assertTrue(event.isPublished());
        verify(outboxEventRepository, times(1)).save(event);
    }

    @Test
    @DisplayName("Should do nothing when no pending outbox events exist")
    void testNoPendingEvents() {
        when(outboxEventRepository.findPendingEvents(any(Pageable.class))).thenReturn(Collections.emptyList());

        outboxPublisher.publishPendingEvents();

        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
        verify(outboxEventRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should leave outbox event unpublished when Kafka broker fails so next tick retries")
    void testKafkaFailureLeavesUnpublished() {
        OutboxEvent event = OutboxEvent.builder()
                .id(UUID.randomUUID())
                .aggregateId(UUID.randomUUID())
                .topic("job.published")
                .payload("{}")
                .published(false)
                .build();

        when(outboxEventRepository.findPendingEvents(any(Pageable.class))).thenReturn(List.of(event));
        CompletableFuture<SendResult<String, String>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Broker down"));
        when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(failedFuture);

        outboxPublisher.publishPendingEvents();

        org.junit.jupiter.api.Assertions.assertFalse(event.isPublished());
        verify(outboxEventRepository, never()).save(any());
    }
}
