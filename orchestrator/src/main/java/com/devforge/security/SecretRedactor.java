package com.devforge.security;

import java.util.regex.Pattern;

/**
 * Redacts API keys, bearer tokens, and passwords from logs and error payloads (SEC-006).
 */
public final class SecretRedactor {
    private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9\\-._~+/]+=*");
    private static final Pattern GOOGLE_KEY_PATTERN = Pattern.compile("AIza[0-9A-Za-z\\-_]{20,}|AQ\\.[A-Za-z0-9\\-_]{20,}");
    private static final Pattern API_KEY_PATTERN = Pattern.compile("(?:sk-|xai-|gsk_)[A-Za-z0-9\\-_]{12,}");
    private static final Pattern GITHUB_PAT_PATTERN = Pattern.compile("(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,}");
    private static final Pattern PASSWORD_KV_PATTERN = Pattern.compile("(?i)(password|secret|api[_-]?key|x-goog-api-key|token)\\s*[:=]\\s*[^\\s,;\"']+");
    private static final Pattern WIN_PATH_PATTERN = Pattern.compile("[A-Za-z]:\\\\[^\\s\"'<>|\\r\\n]+");
    private static final Pattern UNIX_INTERNAL_PATH_PATTERN = Pattern.compile("(?<![A-Za-z0-9_])/(?:data|app|tmp|home|var|etc|fixtures|Users)/[^\\s\"'<>|\\r\\n]*");

    private SecretRedactor() {}

    public static String redact(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String out = BEARER_PATTERN.matcher(input).replaceAll("$1[REDACTED]");
        out = GOOGLE_KEY_PATTERN.matcher(out).replaceAll("[REDACTED_GEMINI_KEY]");
        out = API_KEY_PATTERN.matcher(out).replaceAll("[REDACTED_API_KEY]");
        out = GITHUB_PAT_PATTERN.matcher(out).replaceAll("[REDACTED_GITHUB_TOKEN]");
        out = PASSWORD_KV_PATTERN.matcher(out).replaceAll("$1=[REDACTED]");
        return out;
    }

    /**
     * Redacts secrets AND internal server filesystem paths before returning text in HTTP API responses.
     */
    public static String sanitizeForClient(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String out = redact(input);
        out = WIN_PATH_PATTERN.matcher(out).replaceAll("[REDACTED_PATH]");
        out = UNIX_INTERNAL_PATH_PATTERN.matcher(out).replaceAll("[REDACTED_PATH]");
        return out;
    }
}
