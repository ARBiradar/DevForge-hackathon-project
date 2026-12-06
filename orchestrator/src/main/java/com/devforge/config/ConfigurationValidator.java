package com.devforge.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Validates security-sensitive runtime configuration at application startup without logging secret values.
 */
@Component
public class ConfigurationValidator {
    private static final Logger log = LoggerFactory.getLogger(ConfigurationValidator.class);

    private final DevForgeProperties properties;
    private final Environment environment;

    public ConfigurationValidator(DevForgeProperties properties, Environment environment) {
        this.properties = properties;
        this.environment = environment;
    }

    @PostConstruct
    public void validate() {
        String provider = properties.getAi().getProvider() == null ? "xai" : properties.getAi().getProvider().trim().toLowerCase();
        if (!properties.getAi().getAllowedProviders().contains(provider)) {
            throw new IllegalStateException("devforge.ai.provider '" + provider + "' is not in approved provider list");
        }
        if ("xai".equals(provider)) {
            String baseUrl = properties.getAi().getXaiBaseUrl();
            if (isBlankOrPlaceholder(baseUrl) || (!baseUrl.startsWith("https://") && !baseUrl.startsWith("http://"))) {
                throw new IllegalStateException("XAI_BASE_URL must be a valid HTTP(S) URL (expected https://api.x.ai/v1)");
            }
            if (baseUrl.toLowerCase().contains("api.openai.com")) {
                throw new IllegalStateException("OpenAI endpoints (api.openai.com) are disallowed; set XAI_BASE_URL=https://api.x.ai/v1");
            }
            if (isBlankOrPlaceholder(properties.getAi().getXaiApiKey()) || isPlaceholderSecret(properties.getAi().getXaiApiKey())) {
                log.warn("AI_PROVIDER=xai is active but XAI_API_KEY is unset; AI generation runs will return a configuration error until XAI_API_KEY is set.");
            }
            if (isBlankOrPlaceholder(properties.getAi().resolveEffectiveModel())) {
                log.warn("AI_PROVIDER=xai is active but XAI_MODEL is unset; AI generation runs will return a configuration error until XAI_MODEL is configured.");
            }
        }
        if ("gemini".equals(provider) && isBlankOrPlaceholder(properties.getAi().getGeminiApiKey())) {
            log.warn("AI_PROVIDER=gemini is active but GEMINI_API_KEY is unset; live LLM calls will fail until configured.");
        }

        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            validateProductionSecrets(properties);
        }
    }

    public static void validateProductionSecrets(DevForgeProperties props) {
        if (isPlaceholderSecret(props.getSecurity().getJwtSecret())) {
            throw new IllegalStateException("DEVFORGE_JWT_SECRET must not use a development or template placeholder in prod profile");
        }
        if (isPlaceholderSecret(props.getSecurity().getAdminPassword()) || "admin123!".equals(props.getSecurity().getAdminPassword())) {
            throw new IllegalStateException("DEVFORGE_ADMIN_PASSWORD must be replaced with a strong unique password in prod profile");
        }
        if (isPlaceholderSecret(props.getSecurity().getAuthorPassword()) || "author123!".equals(props.getSecurity().getAuthorPassword())) {
            throw new IllegalStateException("DEVFORGE_AUTHOR_PASSWORD must be replaced with a strong unique password in prod profile");
        }
        String workerSecret = props.getPythonWorker().getSharedSecret();
        if (workerSecret != null && !workerSecret.isBlank() && isPlaceholderSecret(workerSecret)) {
            throw new IllegalStateException("DEVFORGE_WORKER_SECRET must not use a placeholder value in prod profile");
        }
    }

    private static boolean isBlankOrPlaceholder(String v) {
        return v == null || v.isBlank();
    }

    private static boolean isPlaceholderSecret(String v) {
        if (v == null || v.isBlank()) {
            return true;
        }
        String lower = v.toLowerCase();
        return lower.contains("change-in-prod")
                || lower.contains("change-this")
                || lower.contains("replace-with")
                || lower.contains("change-me");
    }
}
