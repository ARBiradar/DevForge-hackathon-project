package com.devforge.pipeline;

import com.devforge.adapter.LanguageAdapter;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Computes difficulty algorithmically from measurable repository & task factors (FR-015).
 */
@Component
public class DifficultyCalculator {
    public record DifficultyAssessment(String label, int score, Map<String, Object> components) {}

    public DifficultyAssessment compute(TaskSpecDto spec, LanguageAdapter.CodeMapResult codeMap) {
        int filesTouched = spec.affectedFiles().size();
        int criteriaCount = spec.acceptanceCriteria().size();
        int reqCount = spec.requirements().size();
        int importFanOut = codeMap.units().stream()
                .filter(u -> spec.affectedFiles().contains(u.filePath()))
                .mapToInt(u -> u.imports().size())
                .sum();
        int methodFanOut = codeMap.units().stream()
                .filter(u -> spec.affectedFiles().contains(u.filePath()))
                .mapToInt(u -> u.methods().size())
                .sum();

        int rawScore = Math.min(100,
                filesTouched * 14
                        + criteriaCount * 8
                        + reqCount * 6
                        + Math.min(25, importFanOut * 2)
                        + Math.min(20, methodFanOut * 2)
        );
        String label = rawScore >= 65 ? "HARD" : (rawScore >= 40 ? "MEDIUM" : "EASY");

        Map<String, Object> components = new LinkedHashMap<>();
        components.put("filesTouched", filesTouched);
        components.put("acceptanceCriteriaCount", criteriaCount);
        components.put("requirementsCount", reqCount);
        components.put("importDependencies", importFanOut);
        components.put("moduleMethods", methodFanOut);
        components.put("computedScore", rawScore);
        return new DifficultyAssessment(label, rawScore, components);
    }
}
