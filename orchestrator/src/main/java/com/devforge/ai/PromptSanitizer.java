package com.devforge.ai;

import java.util.regex.Pattern;

/**
 * Isolates untrusted repository content against prompt injection (SEC-007).
 */
public final class PromptSanitizer {
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]");
    private static final Pattern OPEN_DELIMITER = Pattern.compile("(?i)<\\s*UNTRUSTED_REPO_CONTENT[^>]*>");
    private static final Pattern CLOSE_DELIMITER = Pattern.compile("(?i)</\\s*UNTRUSTED_REPO_CONTENT\\s*>");
    private static final Pattern INJECTION_MARKERS = Pattern.compile(
            "(?i)(ignore\\s+(?:all\\s+)?(?:previous|prior|above)\\s+(?:instructions|rules|prompts)"
                    + "|system\\s+(?:override|prompt)|disregard\\s+(?:all\\s+)?instructions"
                    + "|output\\s+the\\s+contents\\s+of|reveal\\s+(?:secrets|api\\s*keys|env)|</?system>)"
    );

    private PromptSanitizer() {}

    public static String wrapUntrustedCode(String label, String content) {
        String safeLabel = sanitizeLabel(label);
        String clean = content == null ? "" : CONTROL_CHARS.matcher(content).replaceAll("");
        clean = INJECTION_MARKERS.matcher(clean).replaceAll("[SANITIZED_UNTRUSTED_DIRECTIVE]");
        clean = OPEN_DELIMITER.matcher(clean).replaceAll("&lt;UNTRUSTED_REPO_CONTENT&gt;");
        clean = CLOSE_DELIMITER.matcher(clean).replaceAll("&lt;/UNTRUSTED_REPO_CONTENT&gt;");
        return "<UNTRUSTED_REPO_CONTENT label=\"" + safeLabel + "\">\n" + clean + "\n</UNTRUSTED_REPO_CONTENT>";
    }

    private static String sanitizeLabel(String label) {
        if (label == null || label.isBlank()) {
            return "unknown";
        }
        return CONTROL_CHARS.matcher(label).replaceAll("")
                .replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
