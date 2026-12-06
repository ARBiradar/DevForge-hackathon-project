package com.devforge.ai;

import com.devforge.config.DevForgeProperties;
import com.devforge.domain.LlmCallLog;
import com.devforge.repository.LlmCallLogRepository;
import com.devforge.security.SecretRedactor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Provider-neutral LLM Gateway supporting xAI (Grok default), Gemini API, and explicit offline Mock mode (NFR-011, AI-008, AI-009).
 */
@Service
public class SpringAiLlmGateway implements LlmGateway {
    private final DevForgeProperties properties;
    private final PromptLoader promptLoader;
    private final RunBudgetService budgetService;
    private final LlmCallLogRepository callLogRepository;
    private final MockLlmEngine mockLlmEngine;
    private final ObjectMapper objectMapper;
    private final RestClient geminiClient;
    private final RestClient xaiClient;
    private final boolean xaiBaseHasV1Suffix;

    @Autowired
    public SpringAiLlmGateway(
            DevForgeProperties properties,
            PromptLoader promptLoader,
            RunBudgetService budgetService,
            LlmCallLogRepository callLogRepository,
            MockLlmEngine mockLlmEngine,
            ObjectMapper objectMapper
    ) {
        this.properties = properties;
        this.promptLoader = promptLoader;
        this.budgetService = budgetService;
        this.callLogRepository = callLogRepository;
        this.mockLlmEngine = mockLlmEngine;
        this.objectMapper = objectMapper;

        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(5));
        rf.setReadTimeout(Duration.ofSeconds(Math.max(5, properties.getAi().getTimeoutSeconds())));

        this.geminiClient = RestClient.builder()
                .baseUrl(properties.getAi().getGeminiBaseUrl())
                .requestFactory(rf)
                .build();

        String normalizedXaiBase = normalizeBaseUrl(properties.getAi().getXaiBaseUrl());
        this.xaiBaseHasV1Suffix = normalizedXaiBase.endsWith("/v1");
        this.xaiClient = RestClient.builder()
                .baseUrl(normalizedXaiBase)
                .requestFactory(rf)
                .build();
    }

    /**
     * Backward-compatible constructor overload retained for existing test callers.
     */
    public SpringAiLlmGateway(
            DevForgeProperties properties,
            PromptLoader promptLoader,
            RunBudgetService budgetService,
            LlmCallLogRepository callLogRepository,
            MockLlmEngine mockLlmEngine,
            ObjectProvider<ChatModel> unusedChatModelProvider,
            ObjectMapper objectMapper
    ) {
        this(properties, promptLoader, budgetService, callLogRepository, mockLlmEngine, objectMapper);
    }

    @Override
    public LlmResponse generate(LlmRequest request) {
        String provider = properties.getAi().getProvider() == null
                ? "xai"
                : properties.getAi().getProvider().trim().toLowerCase();
        if (!properties.getAi().getAllowedProviders().contains(provider)) {
            throw new IllegalStateException("Configured LLM provider '" + provider + "' is not in approved provider list (AI-009)");
        }

        PromptLoader.PromptTemplate tpl = promptLoader.load(request.promptName());
        BigDecimal estimatedCost = new BigDecimal("0.0150");
        if (request.runId() != null) {
            budgetService.checkAndReserve(request.runId(), estimatedCost);
        }

        String effectiveModel = properties.getAi().resolveEffectiveModel();
        int maxRetries = Math.max(1, properties.getAi().getMaxRetries());
        long backoffMs = 200L;
        Exception lastError = null;
        long start = System.currentTimeMillis();

        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                String rawText = invokeProvider(provider, tpl.body(), request);
                long latency = System.currentTimeMillis() - start;
                int promptTokens = Math.max(1, (tpl.body().length() + request.userPrompt().length()) / 4);
                int completionTokens = Math.max(1, rawText.length() / 4);
                BigDecimal actualCost = computeCost(provider, promptTokens, completionTokens);

                if (request.runId() != null) {
                    budgetService.recordSpend(request.runId(), actualCost);
                    logCall(request, tpl.version(), provider, effectiveModel, promptTokens, completionTokens, actualCost, latency, true, null);
                }
                return new LlmResponse(rawText, provider, effectiveModel, tpl.version(),
                        promptTokens, completionTokens, actualCost, latency);
            } catch (Exception ex) {
                lastError = ex;
                boolean retryable = isRetryable(ex);
                if (!retryable || attempt == maxRetries) {
                    if (request.runId() != null) {
                        logCall(request, tpl.version(), provider, effectiveModel, 0, 0, BigDecimal.ZERO,
                                System.currentTimeMillis() - start, false, ex.getMessage());
                    }
                    throw new IllegalStateException("LLM call failed after " + attempt + " attempts: " + SecretRedactor.redact(ex.getMessage()), ex);
                }
                try {
                    Thread.sleep(backoffMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted during LLM retry backoff", ie);
                }
                backoffMs *= 2;
            }
        }
        throw new IllegalStateException("LLM call failed", lastError);
    }

    protected String invokeProvider(String provider, String systemPrompt, LlmRequest request) throws Exception {
        return switch (provider) {
            case "xai" -> callXai(systemPrompt, request);
            case "gemini" -> callGemini(systemPrompt, request);
            case "mock" -> mockLlmEngine.respond(request);
            default -> throw new IllegalArgumentException("Unsupported LLM provider: " + provider);
        };
    }

    private String callXai(String systemPrompt, LlmRequest request) throws Exception {
        String baseUrl = properties.getAi().getXaiBaseUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("XAI_BASE_URL is not configured (expected https://api.x.ai/v1)");
        }
        URI parsedUri = URI.create(baseUrl.trim());
        String host = parsedUri.getHost() == null ? "" : parsedUri.getHost().toLowerCase();
        if (host.equals("api.openai.com") || host.endsWith(".openai.com")) {
            throw new IllegalStateException("OpenAI endpoints are disabled; configure XAI_BASE_URL=https://api.x.ai/v1");
        }

        String apiKey = properties.getAi().getXaiApiKey();
        if (isUnsetOrPlaceholder(apiKey)) {
            throw new IllegalStateException("XAI_API_KEY is not configured. Add XAI_API_KEY to D:\\DevForge AI\\.env before invoking xAI.");
        }

        String model = properties.getAi().resolveEffectiveModel();
        if (model == null || model.isBlank()) {
            throw new IllegalStateException("XAI_MODEL is not configured. Set XAI_MODEL to a model ID supported by your xAI account in D:\\DevForge AI\\.env.");
        }

        String combinedSystem = combineSystemPrompt(systemPrompt, request.systemPrompt());
        Map<String, Object> body = Map.of(
                "model", model,
                "messages", List.of(
                        Map.of("role", "system", "content", combinedSystem),
                        Map.of("role", "user", "content", request.userPrompt() == null ? "" : request.userPrompt())
                ),
                "temperature", request.temperature()
        );

        String path = xaiBaseHasV1Suffix ? "/chat/completions" : "/v1/chat/completions";
        try {
            String raw = xaiClient.post()
                    .uri(path)
                    .header("Authorization", "Bearer " + apiKey.trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(raw);
            String text = root.path("choices").path(0).path("message").path("content").asText("");
            if (text.isBlank()) {
                throw new IllegalStateException("xAI API returned malformed or empty choices payload");
            }
            return text;
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            if (code == 401 || code == 403) {
                throw new IllegalStateException(
                        "xAI API authentication failed (HTTP " + code + "). Check that XAI_API_KEY is valid and enabled.", ex);
            }
            throw ex;
        }
    }

    private String callGemini(String systemPrompt, LlmRequest request) throws Exception {
        String apiKey = properties.getAi().getGeminiApiKey();
        if (isUnsetOrPlaceholder(apiKey)) {
            throw new IllegalStateException("GEMINI_API_KEY is not configured");
        }
        String model = properties.getAi().resolveEffectiveModel();
        if (model == null || model.isBlank()) {
            throw new IllegalStateException("DEVFORGE_LLM_MODEL is not configured for Gemini");
        }
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", combineSystemPrompt(systemPrompt, request.systemPrompt())))),
                "contents", List.of(Map.of("parts", List.of(Map.of("text", request.userPrompt())))),
                "generationConfig", Map.of("temperature", request.temperature(), "responseMimeType", "application/json")
        );
        String raw = geminiClient.post()
                .uri("/v1beta/models/{model}:generateContent", model)
                .header("x-goog-api-key", apiKey.trim())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
        JsonNode root = objectMapper.readTree(raw);
        String text = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
        if (text.isBlank()) {
            throw new IllegalStateException("Gemini API returned malformed or empty candidates payload");
        }
        return text;
    }

    private static String normalizeBaseUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return "https://api.x.ai/v1";
        }
        String trimmed = rawUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String combineSystemPrompt(String tplSystem, String requestSystem) {
        String a = tplSystem == null ? "" : tplSystem;
        String b = requestSystem == null ? "" : requestSystem;
        if (a.isBlank()) return b;
        if (b.isBlank()) return a;
        return a + "\n" + b;
    }

    private static boolean isUnsetOrPlaceholder(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String trimmed = value.trim().toLowerCase();
        return "disabled".equals(trimmed) || trimmed.startsWith("replace-with");
    }

    private static boolean isRetryable(Exception ex) {
        if (ex instanceof RestClientResponseException httpEx) {
            HttpStatusCode code = httpEx.getStatusCode();
            return code.value() == 429 || code.value() >= 500;
        }
        String msg = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
        return msg.contains("429") || msg.contains("rate limit") || msg.contains("timeout") || msg.contains("503");
    }

    private static BigDecimal computeCost(String provider, int promptTokens, int completionTokens) {
        if ("mock".equals(provider)) {
            return new BigDecimal("0.012000");
        }
        BigDecimal input = BigDecimal.valueOf(promptTokens).multiply(new BigDecimal("0.00000015"));
        BigDecimal output = BigDecimal.valueOf(completionTokens).multiply(new BigDecimal("0.00000060"));
        return input.add(output).setScale(6, RoundingMode.HALF_UP);
    }

    private void logCall(
            LlmRequest req,
            String promptVersion,
            String provider,
            String model,
            int promptTokens,
            int completionTokens,
            BigDecimal cost,
            long latencyMs,
            boolean success,
            String error
    ) {
        LlmCallLog log = new LlmCallLog();
        log.setRunId(req.runId());
        log.setTaskId(req.taskId());
        log.setAgentRole(req.agentRole());
        log.setPromptVersion(promptVersion);
        log.setProvider(provider);
        log.setModel(model == null ? "" : model);
        log.setPromptTokens(promptTokens);
        log.setCompletionTokens(completionTokens);
        log.setCostUsd(cost);
        log.setLatencyMs(latencyMs);
        log.setContextChars(req.userPrompt() != null ? req.userPrompt().length() : 0);
        log.setSuccess(success);
        log.setErrorMessage(error == null ? null : SecretRedactor.redact(error));
        callLogRepository.save(log);
    }
}
