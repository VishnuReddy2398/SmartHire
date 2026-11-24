package com.smarthire.ai.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
}
