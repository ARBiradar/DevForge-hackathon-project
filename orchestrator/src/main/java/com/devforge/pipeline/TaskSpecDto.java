package com.devforge.pipeline;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record TaskSpecDto(
        @NotBlank String title,
        @NotBlank String type,
        @NotBlank String description,
        @NotEmpty List<String> requirements,
        @NotEmpty List<String> acceptanceCriteria,
        @NotEmpty List<String> affectedFiles,
        List<String> hints
) {}
