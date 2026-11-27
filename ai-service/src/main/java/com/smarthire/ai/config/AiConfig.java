package com.smarthire.ai.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Locale;

@Slf4j
@Configuration
@EnableConfigurationProperties(AiProviderProperties.class)
public class AiConfig {

    public record ResolvedProvider(
            String provider,
            String baseUrl,
            String completionsPath,
            String apiKey,
            String model,
            double temperature
    ) {}

    @Bean
    @Primary
    public ChatModel chatModel(AiProviderProperties props) {
        ResolvedProvider resolved = resolveProvider(props);
        log.info("Configured SmartHire AI provider='{}', model='{}', baseUrl='{}'",
                resolved.provider(), resolved.model(), resolved.baseUrl());

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(25));

        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(resolved.baseUrl())
                .completionsPath(resolved.completionsPath())
                .apiKey(resolved.apiKey())
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .build();

        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(resolved.model())
                .temperature(resolved.temperature())
                .build();

        return OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options)
                .build();
    }

    public ResolvedProvider resolveProvider(AiProviderProperties props) {
        String requested = props.getProvider() != null
                ? props.getProvider().trim().toLowerCase(Locale.ROOT)
                : "auto";

        boolean hasOpenAi = isRealValue(props.getOpenai().getApiKey());
        boolean hasGemini = isRealValue(props.getGemini().getApiKey());
        boolean hasOpenRouter = isRealValue(props.getOpenrouter().getApiKey());
        boolean hasLocalUrl = isRealValue(props.getLocal().getBaseUrl());

        String selected = switch (requested) {
            case "openai" -> requireConfigured("openai", hasOpenAi, "OPENAI_API_KEY");
            case "gemini" -> requireConfigured("gemini", hasGemini, "GEMINI_API_KEY");
            case "openrouter" -> requireConfigured("openrouter", hasOpenRouter, "OPENROUTER_API_KEY");
            case "ollama", "local" -> "local";
            case "auto", "" -> {
                if (hasOpenAi) yield "openai";
                if (hasGemini) yield "gemini";
                if (hasOpenRouter) yield "openrouter";
                if (hasLocalUrl) yield "local";
                if (props.isRequireProvider()) {
                    throw new IllegalStateException(
                            "No AI provider configured for production: set one of OPENAI_API_KEY, GEMINI_API_KEY, OPENROUTER_API_KEY, or OLLAMA_BASE_URL/LOCAL_LLM_BASE_URL");
                }
                yield "openrouter";
            }
            default -> throw new IllegalArgumentException(
                    "Unsupported AI_PROVIDER '" + requested + "'. Supported: auto, openai, gemini, openrouter, ollama, local");
        };

        if (props.isRequireProvider() && "local".equals(selected) && !hasLocalUrl && !hasOpenAi && !hasGemini && !hasOpenRouter) {
            throw new IllegalStateException("Local LLM selected in production without OLLAMA_BASE_URL or LOCAL_LLM_BASE_URL");
        }

        String overrideModel = isRealValue(props.getModel()) ? props.getModel().trim() : null;
        double temp = props.getTemperature();

        return switch (selected) {
            case "openai" -> new ResolvedProvider(
                    "openai",
                    normalizeBaseUrl(props.getOpenai().getBaseUrl(), "https://api.openai.com", true),
                    "/v1/chat/completions",
                    props.getOpenai().getApiKey().trim(),
                    overrideModel != null ? overrideModel : defaultOr(props.getOpenai().getDefaultModel(), "gpt-4o-mini"),
                    temp
            );
            case "gemini" -> new ResolvedProvider(
                    "gemini",
                    normalizeBaseUrl(props.getGemini().getBaseUrl(), "https://generativelanguage.googleapis.com/v1beta/openai", false),
                    "/chat/completions",
                    props.getGemini().getApiKey().trim(),
                    overrideModel != null ? overrideModel : defaultOr(props.getGemini().getDefaultModel(), "gemini-2.0-flash"),
                    temp
            );
            case "local" -> new ResolvedProvider(
                    "local",
                    normalizeBaseUrl(props.getLocal().getBaseUrl(), "http://localhost:11434", true),
                    "/v1/chat/completions",
                    isRealValue(props.getLocal().getApiKey()) ? props.getLocal().getApiKey().trim() : "local-llm",
                    overrideModel != null ? overrideModel : defaultOr(props.getLocal().getDefaultModel(), "llama3.2"),
                    temp
            );
            default -> new ResolvedProvider(
                    "openrouter",
                    normalizeBaseUrl(props.getOpenrouter().getBaseUrl(), "https://openrouter.ai/api", true),
                    "/v1/chat/completions",
                    hasOpenRouter ? props.getOpenrouter().getApiKey().trim() : "free-tier-key",
                    overrideModel != null ? overrideModel : defaultOr(props.getOpenrouter().getDefaultModel(), "meta-llama/llama-3.1-8b-instruct:free"),
                    temp
            );
        };
    }

    private String requireConfigured(String providerName, boolean present, String envName) {
        if (!present) {
            throw new IllegalStateException("AI_PROVIDER='" + providerName + "' requires non-empty " + envName);
        }
        return providerName;
    }

    private static String normalizeBaseUrl(String configured, String fallback, boolean stripV1Suffix) {
        String raw = isRealValue(configured) ? configured.trim() : fallback;
        while (raw.endsWith("/")) {
            raw = raw.substring(0, raw.length() - 1);
        }
        if (stripV1Suffix && raw.endsWith("/v1")) {
            raw = raw.substring(0, raw.length() - 3);
        }
        return raw;
    }

    private static String defaultOr(String value, String fallback) {
        return isRealValue(value) ? value.trim() : fallback;
    }

    private static boolean isRealValue(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String lower = value.trim().toLowerCase(Locale.ROOT);
        return !lower.equals("free-tier-key")
                && !lower.startsWith("aiza_your_")
                && !lower.startsWith("sk-or-your_")
                && !lower.startsWith("sk-your_")
                && !lower.startsWith("change_me");
    }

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
