package com.smarthire.ai.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.time.Duration;

@Configuration
public class AiConfig {

    @Bean
    public ChatClient chatClient(ChatModel chatModel) {
        return ChatClient.builder(chatModel)
                .defaultSystem("""
                        You are SmartHire AI, an intelligent recruitment intelligence assistant.
                        Analyze resumes, job descriptions, and recruitment queries with high accuracy.
                        Always output valid JSON when structured schemas are requested.
                        Never invent facts or hallucinate candidate experience not present in the context.
                        """)
                .build();
    }

    /**
     * Bound downstream HTTP connect/read waits for Spring AI model clients so stalled
     * third-party LLM endpoints fail cleanly into fallback paths instead of exhausting Tomcat threads.
     */
    @Bean
    public RestClientCustomizer aiRestClientTimeoutCustomizer() {
        return builder -> {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Duration.ofSeconds(3));
            factory.setReadTimeout(Duration.ofSeconds(25));
            builder.requestFactory(factory);
        };
    }
}
