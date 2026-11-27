package com.smarthire.ai.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AiConfigTest {

    private final AiConfig aiConfig = new AiConfig();

    @Test
    @DisplayName("Auto-detects OpenAI when only OPENAI_API_KEY is supplied")
    void testAutoSelectsOpenAi() {
        AiProviderProperties props = new AiProviderProperties();
        props.getOpenai().setApiKey("sk-proj-real-openai-key");

        var resolved = aiConfig.resolveProvider(props);

        assertEquals("openai", resolved.provider());
        assertEquals("https://api.openai.com", resolved.baseUrl());
        assertEquals("/v1/chat/completions", resolved.completionsPath());
        assertEquals("gpt-4o-mini", resolved.model());
        assertNotNull(aiConfig.chatModel(props));
    }

    @Test
    @DisplayName("Auto-detects Google Gemini via OpenAI-compatible endpoint when GEMINI_API_KEY is supplied")
    void testAutoSelectsGemini() {
        AiProviderProperties props = new AiProviderProperties();
        props.getGemini().setApiKey("AIzaSyRealGeminiKey123");

        var resolved = aiConfig.resolveProvider(props);

        assertEquals("gemini", resolved.provider());
        assertEquals("https://generativelanguage.googleapis.com/v1beta/openai", resolved.baseUrl());
        assertEquals("/chat/completions", resolved.completionsPath());
        assertEquals("gemini-2.0-flash", resolved.model());
        assertNotNull(aiConfig.chatModel(props));
    }

    @Test
    @DisplayName("Auto-detects OpenRouter and strips duplicate /v1 suffix from baseUrl")
    void testAutoSelectsOpenRouterNormalized() {
        AiProviderProperties props = new AiProviderProperties();
        props.getOpenrouter().setApiKey("sk-or-v1-real-key");
        props.getOpenrouter().setBaseUrl("https://openrouter.ai/api/v1/");

        var resolved = aiConfig.resolveProvider(props);

        assertEquals("openrouter", resolved.provider());
        assertEquals("https://openrouter.ai/api", resolved.baseUrl());
        assertEquals("/v1/chat/completions", resolved.completionsPath());
        assertEquals("meta-llama/llama-3.1-8b-instruct:free", resolved.model());
    }

    @Test
    @DisplayName("Auto-detects local Ollama / LM Studio / vLLM endpoint without requiring a cloud API key")
    void testAutoSelectsLocalLlm() {
        AiProviderProperties props = new AiProviderProperties();
        props.getGemini().setApiKey("AIza_YOUR_GEMINI_API_KEY_HERE"); // placeholder ignored
        props.getLocal().setBaseUrl("http://localhost:11434/v1/");
        props.getLocal().setDefaultModel("qwen2.5:14b");

        var resolved = aiConfig.resolveProvider(props);

        assertEquals("local", resolved.provider());
        assertEquals("http://localhost:11434", resolved.baseUrl());
        assertEquals("/v1/chat/completions", resolved.completionsPath());
        assertEquals("qwen2.5:14b", resolved.model());
        assertEquals("local-llm", resolved.apiKey());
    }

    @Test
    @DisplayName("Production mode requires at least one real key or local URL, and passes when any single provider is supplied")
    void testProductionRequireProviderGuardAndExplicitSwitch() {
        AiProviderProperties emptyProd = new AiProviderProperties();
        emptyProd.setRequireProvider(true);
        assertThrows(IllegalStateException.class, () -> aiConfig.resolveProvider(emptyProd));

        // Providing ONLY Gemini satisfies prod requirement
        emptyProd.getGemini().setApiKey("AIzaSyProdGeminiKey");
        assertEquals("gemini", aiConfig.resolveProvider(emptyProd).provider());

        // Explicit AI_PROVIDER honors model override cleanly
        emptyProd.setProvider("local");
        emptyProd.getLocal().setBaseUrl("http://vllm:8000");
        emptyProd.setModel("meta-llama/Meta-Llama-3-8B-Instruct");
        var explicitLocal = aiConfig.resolveProvider(emptyProd);
        assertEquals("local", explicitLocal.provider());
        assertEquals("meta-llama/Meta-Llama-3-8B-Instruct", explicitLocal.model());

        // Explicit provider missing key fails fast
        AiProviderProperties badExplicit = new AiProviderProperties();
        badExplicit.setProvider("openai");
        assertThrows(IllegalStateException.class, () -> aiConfig.resolveProvider(badExplicit));

        assertNotNull(aiConfig.aiRestClientTimeoutCustomizer());
    }
}
