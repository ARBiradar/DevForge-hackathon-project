package com.devforge.pipeline;

import com.devforge.ai.LlmGateway;
import com.devforge.ai.LlmRequest;
import com.devforge.ai.LlmResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class QualityRubricEvaluator {
    private final LlmGateway llmGateway;
    private final ObjectMapper objectMapper;

    public QualityRubricEvaluator(LlmGateway llmGateway, ObjectMapper objectMapper) {
        this.llmGateway = llmGateway;
        this.objectMapper = objectMapper;
    }

    public double evaluate(UUID runId, TaskSpecDto spec) {
        try {
            String prompt = "Evaluate task:\nTitle: " + spec.title()
                    + "\nDescription: " + spec.description()
                    + "\nCriteria: " + spec.acceptanceCriteria()
                    + "\nFiles: " + spec.affectedFiles();
            LlmResponse resp = llmGateway.generate(new LlmRequest(
                    runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md",
                    "Score clarity, relevance, and testability.", prompt, 0.0, 256
            ));
            JsonNode node = objectMapper.readTree(extractJson(resp.content()));
            double overall = node.path("overall").asDouble(0.0);
            if (overall <= 0.0) {
                overall = (node.path("clarity").asDouble(0.7) + node.path("relevance").asDouble(0.7) + node.path("testability").asDouble(0.7)) / 3.0;
            }
            return Math.max(0.0, Math.min(1.0, Math.round(overall * 1000.0) / 1000.0));
        } catch (Exception ex) {
            // Deterministic fallback rubric check if LLM returned unparseable output
            boolean hasFiles = !spec.affectedFiles().isEmpty();
            boolean hasCriteria = spec.acceptanceCriteria().size() >= 2;
            return (hasFiles && hasCriteria) ? 0.75 : 0.40;
        }
    }

    public static String extractJson(String text) {
        if (text == null) return "{}";
        String trimmed = text.trim();
        if (trimmed.startsWith("```")) {
            int firstBrace = trimmed.indexOf('{');
            int lastBrace = trimmed.lastIndexOf('}');
            if (firstBrace >= 0 && lastBrace > firstBrace) {
                return trimmed.substring(firstBrace, lastBrace + 1);
            }
        }
        return trimmed;
    }
}
