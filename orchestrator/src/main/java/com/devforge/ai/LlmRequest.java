package com.devforge.ai;

import java.util.UUID;

public record LlmRequest(
        UUID runId,
        UUID taskId,
        String agentRole,
        String promptName,
        String systemPrompt,
        String userPrompt,
        double temperature,
        int maxTokens
) {}
