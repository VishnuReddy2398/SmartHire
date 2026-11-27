package com.smarthire.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Multi-provider LLM configuration supporting OpenAI, Google Gemini, OpenRouter,
 * and self-hosted OpenAI-compatible local runtimes (Ollama, vLLM, LM Studio).
 */
@Data
@ConfigurationProperties(prefix = "smarthire.ai")
public class AiProviderProperties {

    private String provider = "auto";
    private String model = "";
    private double temperature = 0.2;
    private boolean requireProvider = false;

    private ProviderEndpoint openai = new ProviderEndpoint("https://api.openai.com", "", "gpt-4o-mini");
    private ProviderEndpoint gemini = new ProviderEndpoint("https://generativelanguage.googleapis.com/v1beta/openai", "", "gemini-2.0-flash");
    private ProviderEndpoint openrouter = new ProviderEndpoint("https://openrouter.ai/api", "", "meta-llama/llama-3.1-8b-instruct:free");
    private ProviderEndpoint local = new ProviderEndpoint("", "", "llama3.2");

    @Data
    public static class ProviderEndpoint {
        private String baseUrl = "";
        private String apiKey = "";
        private String defaultModel = "";

        public ProviderEndpoint() {
        }

        public ProviderEndpoint(String baseUrl, String apiKey, String defaultModel) {
            this.baseUrl = baseUrl;
            this.apiKey = apiKey;
            this.defaultModel = defaultModel;
        }
    }
}
