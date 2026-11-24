package com.smarthire.job.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaConfig {

    @Value("${kafka.topics.job-created:job.created}")
    private String jobCreatedTopic;

    @Value("${kafka.topics.job-published:job.published}")
    private String jobPublishedTopic;

    @Value("${kafka.topics.job-closed:job.closed}")
    private String jobClosedTopic;

    @Bean
    public NewTopic jobCreatedTopic() {
        return TopicBuilder.name(jobCreatedTopic)
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic jobPublishedTopic() {
        return TopicBuilder.name(jobPublishedTopic)
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic jobClosedTopic() {
        return TopicBuilder.name(jobClosedTopic)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
