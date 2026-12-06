package com.devforge.pipeline;

import java.util.List;
import java.util.UUID;

/**
 * Physically isolated input contract for TestGeneratorService (FR-032, AI-005).
 * Deliberately contains ZERO solution patch or solver reasoning fields.
 */
public record TestGenContext(
        UUID runId,
        UUID taskId,
        String taskTitle,
        String taskDescription,
        List<String> requirements,
        List<String> acceptanceCriteria,
        List<String> affectedFiles,
        String readOnlyPublicSignatures
) {}
