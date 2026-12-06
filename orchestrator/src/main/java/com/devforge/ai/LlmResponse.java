package com.devforge.ai;

import java.math.BigDecimal;

public record LlmResponse(
        String content,
        String provider,
        String model,
        String promptVersion,
        int promptTokens,
        int completionTokens,
        BigDecimal costUsd,
        long latencyMs
) {}
