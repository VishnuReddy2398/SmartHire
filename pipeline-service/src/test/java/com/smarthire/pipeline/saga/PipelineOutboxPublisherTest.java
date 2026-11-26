package com.smarthire.pipeline.saga;

import com.smarthire.pipeline.entity.OutboxEvent;
import com.smarthire.pipeline.repository.OutboxEventRepository;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PipelineOutboxPublisherTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @InjectMocks
    private PipelineOutboxPublisher publisher;

    @Test
    @DisplayName("CR-011: Relay pending pipeline outbox events to Kafka and mark published")
    void testPublishPendingEventsSuccess() {
        UUID aggId = UUID.randomUUID();
        OutboxEvent event = OutboxEvent.builder()
                .id(UUID.randomUUID())
                .aggregateId(aggId)
                .aggregateType("Application")
                .eventType("application.created")
                .topic("application.created")
                .payload("{\"status\":\"APPLIED\"}")
                .published(false)
                .build();

        when(outboxEventRepository.findPendingEvents(any(Pageable.class))).thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("application.created"), eq(aggId.toString()), anyString()))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        publisher.publishPendingEvents();

        assertTrue(event.isPublished());
        assertNotNull(event.getPublishedAt());
        verify(outboxEventRepository, times(1)).save(event);
    }

    @Test
    @DisplayName("No-op on empty outbox and break early when broker fails")
    void testEmptyAndBrokerFailureBackoff() {
        when(outboxEventRepository.findPendingEvents(any(Pageable.class))).thenReturn(Collections.emptyList());
        publisher.publishPendingEvents();
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());

        OutboxEvent e1 = OutboxEvent.builder().id(UUID.randomUUID()).aggregateId(UUID.randomUUID())
                .topic("application.hired").payload("{}").published(false).build();
        OutboxEvent e2 = OutboxEvent.builder().id(UUID.randomUUID()).aggregateId(UUID.randomUUID())
                .topic("application.rejected").payload("{}").published(false).build();

        when(outboxEventRepository.findPendingEvents(any(Pageable.class))).thenReturn(List.of(e1, e2));
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new RuntimeException("Broker unavailable"));
        when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(failed);

        publisher.publishPendingEvents();

        assertFalse(e1.isPublished());
        verify(kafkaTemplate, times(1)).send(anyString(), anyString(), anyString());
        verify(outboxEventRepository, never()).save(any());
    }
}
