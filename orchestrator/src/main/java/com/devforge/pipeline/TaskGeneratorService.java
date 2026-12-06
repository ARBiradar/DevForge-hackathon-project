package com.devforge.pipeline;

import com.devforge.adapter.LanguageAdapter;
import com.devforge.ai.ContextRetrievalService;
import com.devforge.ai.LlmGateway;
import com.devforge.ai.LlmRequest;
import com.devforge.ai.LlmResponse;
import com.devforge.config.DevForgeProperties;
import com.devforge.domain.ChallengeTask;
import com.devforge.domain.PipelineRun;
import com.devforge.domain.RepositoryEntity;
import com.devforge.repository.ChallengeTaskRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@Service
public class TaskGeneratorService {
    private static final double MIN_QUALITY_SCORE = 0.60;

    private final LlmGateway llmGateway;
    private final ContextRetrievalService contextService;
    private final DifficultyCalculator difficultyCalculator;
    private final QualityRubricEvaluator rubricEvaluator;
    private final SimilarityService similarityService;
    private final ChallengeTaskRepository taskRepository;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final DevForgeProperties properties;

    public TaskGeneratorService(
            LlmGateway llmGateway,
            ContextRetrievalService contextService,
            DifficultyCalculator difficultyCalculator,
            QualityRubricEvaluator rubricEvaluator,
            SimilarityService similarityService,
            ChallengeTaskRepository taskRepository,
            ObjectMapper objectMapper,
            Validator validator,
            DevForgeProperties properties
    ) {
        this.llmGateway = llmGateway;
        this.contextService = contextService;
        this.difficultyCalculator = difficultyCalculator;
        this.rubricEvaluator = rubricEvaluator;
        this.similarityService = similarityService;
        this.taskRepository = taskRepository;
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.properties = properties;
    }

    public List<ChallengeTask> generateBatch(
            PipelineRun run,
            RepositoryEntity repo,
            LanguageAdapter.CodeMapResult codeMap,
            int requestedCount,
            List<String> allowedTypes,
            double similarityThreshold,
            boolean requireHumanReview
    ) {
        Path repoRoot = Path.of(repo.getLocalClonePath()).toAbsolutePath().normalize();
        String retrievalContext = contextService.buildTaskGenerationContext(repoRoot, codeMap);
        List<String> types = (allowedTypes == null || allowedTypes.isEmpty())
                ? List.of("FEATURE", "BUG_FIX", "CODE_IMPROVEMENT")
                : allowedTypes;

        List<ChallengeTask> created = new ArrayList<>();
        for (int i = 1; i <= requestedCount; i++) {
            String targetType = types.get((i - 1) % types.size());
            ChallengeTask task = generateSingleTask(run, repoRoot, codeMap, retrievalContext, i, targetType, requireHumanReview);
            if (task != null) {
                created.add(taskRepository.save(task));
            }
        }
        similarityService.analyzeAndMarkDuplicates(run.getId(), created, similarityThreshold);
        return taskRepository.findByRunIdOrderByCreatedAtAsc(run.getId());
    }

    private ChallengeTask generateSingleTask(
            PipelineRun run,
            Path repoRoot,
            LanguageAdapter.CodeMapResult codeMap,
            String retrievalContext,
            int slot,
            String targetType,
            boolean requireHumanReview
    ) {
        String extId = "TASK-" + String.format("%03d", slot);
        String promptVersion = "task-generator-v1.0.0";
        TaskSpecDto validSpec = null;
        String failureReason = "Failed schema validation";

        for (int attempt = 1; attempt <= 3; attempt++) {
            String userPrompt = "TASK_SLOT=" + slot + "\nTARGET_TYPE=" + targetType + "\n" + retrievalContext;
            LlmResponse resp = llmGateway.generate(new LlmRequest(
                    run.getId(), null, "TASK_GENERATOR", "task-generator-v1.md",
                    "Generate a realistic " + targetType + " task strictly referencing real repository files.",
                    userPrompt, properties.getAi().getTemperature(), 1500
            ));
            promptVersion = resp.promptVersion();
            try {
                TaskSpecDto candidate = objectMapper.readValue(QualityRubricEvaluator.extractJson(resp.content()), TaskSpecDto.class);
                Set<ConstraintViolation<TaskSpecDto>> violations = validator.validate(candidate);
                if (!violations.isEmpty()) {
                    failureReason = "Schema validation failed: " + violations.iterator().next().getMessage();
                    continue;
                }
                if (!allAffectedFilesExist(repoRoot, candidate.affectedFiles())) {
                    failureReason = "Task referenced non-existent repository files: " + candidate.affectedFiles();
                    continue;
                }
                validSpec = candidate;
                break;
            } catch (Exception ex) {
                failureReason = "Malformed LLM JSON output: " + ex.getMessage();
            }
        }

        if (validSpec == null) {
            ChallengeTask rejected = new ChallengeTask();
            rejected.setRunId(run.getId());
            rejected.setExternalTaskId(extId);
            rejected.setTaskType(targetType);
            rejected.setTitle("Invalid Task Candidate #" + slot);
            rejected.setDescription(failureReason);
            rejected.setRequirementsJson("[]");
            rejected.setAcceptanceCriteriaJson("[]");
            rejected.setAffectedFilesJson("[]");
            rejected.setDifficultyLabel("MEDIUM");
            rejected.setState("REJECTED");
            rejected.setRejectionReason(failureReason);
            rejected.setPromptVersion(promptVersion);
            return rejected;
        }

        DifficultyCalculator.DifficultyAssessment diff = difficultyCalculator.compute(validSpec, codeMap);
        double quality = rubricEvaluator.evaluate(run.getId(), validSpec);

        ChallengeTask task = new ChallengeTask();
        task.setRunId(run.getId());
        task.setExternalTaskId(extId);
        task.setTaskType(normalizeType(validSpec.type(), targetType));
        task.setTitle(validSpec.title());
        task.setDescription(validSpec.description());
        task.setDifficultyLabel(diff.label());
        task.setDifficultyScore(diff.score());
        task.setQualityScore(quality);
        task.setPromptVersion(promptVersion);
        try {
            task.setRequirementsJson(objectMapper.writeValueAsString(validSpec.requirements()));
            task.setAcceptanceCriteriaJson(objectMapper.writeValueAsString(validSpec.acceptanceCriteria()));
            task.setAffectedFilesJson(objectMapper.writeValueAsString(validSpec.affectedFiles()));
            task.setHintsJson(objectMapper.writeValueAsString(validSpec.hints() == null ? List.of() : validSpec.hints()));
            task.setDifficultyComponentsJson(objectMapper.writeValueAsString(diff.components()));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize task fields", ex);
        }

        if (quality < MIN_QUALITY_SCORE) {
            task.setState("REJECTED");
            task.setRejectionReason(String.format("Quality rubric score %.2f below minimum %.2f", quality, MIN_QUALITY_SCORE));
        } else {
            task.setState(requireHumanReview ? "AWAITING_APPROVAL" : "GENERATED");
        }
        return task;
    }

    private boolean allAffectedFilesExist(Path repoRoot, List<String> files) {
        Path normalizedRoot = repoRoot.toAbsolutePath().normalize();
        for (String rel : files) {
            if (rel == null || rel.isBlank() || rel.contains("..")) {
                return false;
            }
            Path p = normalizedRoot.resolve(rel).normalize();
            if (!p.startsWith(normalizedRoot) || !Files.isRegularFile(p)) {
                return false;
            }
        }
        return true;
    }

    private static String normalizeType(String raw, String fallback) {
        if (raw == null) return fallback;
        String up = raw.trim().toUpperCase().replace('-', '_').replace(' ', '_');
        if (up.equals("FEATURE") || up.equals("BUG_FIX") || up.equals("CODE_IMPROVEMENT")) {
            return up;
        }
        return fallback;
    }
}
