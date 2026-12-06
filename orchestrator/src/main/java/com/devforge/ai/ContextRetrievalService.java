package com.devforge.ai;

import com.devforge.adapter.LanguageAdapter;
import com.devforge.config.DevForgeProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Retrieves bounded, relevant repository snippets for LLM requests (FR-007, AI-003).
 * Never dumps the entire repository into a single prompt.
 */
@Service
public class ContextRetrievalService {
    private final DevForgeProperties properties;

    public ContextRetrievalService(DevForgeProperties properties) {
        this.properties = properties;
    }

    public String buildTaskGenerationContext(Path repoRoot, LanguageAdapter.CodeMapResult codeMap) {
        int cap = properties.getAi().getMaxContextChars();
        StringBuilder sb = new StringBuilder();
        sb.append("CodeMap Summary (totalFiles=").append(codeMap.totalFiles())
                .append(", totalLines=").append(codeMap.totalLines()).append("):\n");
        for (LanguageAdapter.CodeUnit u : codeMap.units()) {
            String line = "- " + u.filePath() + " [" + u.stereotype() + "] methods=" + u.methods()
                    + (u.endpoints().isEmpty() ? "" : " endpoints=" + u.endpoints()) + "\n";
            if (sb.length() + line.length() > cap / 2) {
                break;
            }
            sb.append(line);
        }
        for (LanguageAdapter.CodeUnit u : codeMap.units()) {
            if ("Service".equals(u.stereotype()) || "RestController".equals(u.stereotype()) || "MODULE".equals(u.stereotype())) {
                appendFileSnippet(repoRoot, u.filePath(), sb, cap);
            }
        }
        return sb.length() > cap ? sb.substring(0, cap) : sb.toString();
    }

    public String buildFocusedFileContext(Path repoRoot, List<String> files) {
        int cap = properties.getAi().getMaxContextChars();
        StringBuilder sb = new StringBuilder();
        for (String rel : files) {
            appendFileSnippet(repoRoot, rel, sb, cap);
        }
        return sb.length() > cap ? sb.substring(0, cap) : sb.toString();
    }

    private void appendFileSnippet(Path repoRoot, String relPath, StringBuilder sb, int cap) {
        if (sb.length() >= cap) {
            return;
        }
        Path p = repoRoot.resolve(relPath).normalize();
        if (!p.startsWith(repoRoot.normalize()) || !Files.isRegularFile(p)) {
            return;
        }
        try {
            String content = Files.readString(p);
            String wrapped = PromptSanitizer.wrapUntrustedCode(relPath, content) + "\n";
            int remaining = cap - sb.length();
            if (wrapped.length() <= remaining) {
                sb.append(wrapped);
            } else if (remaining > 120) {
                sb.append(wrapped, 0, remaining - 20).append("\n<!-- truncated -->\n");
            }
        } catch (IOException ignored) {
        }
    }
}
