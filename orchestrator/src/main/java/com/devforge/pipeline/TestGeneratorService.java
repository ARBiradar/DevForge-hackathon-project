package com.devforge.pipeline;

import com.devforge.adapter.LanguageAdapter;
import com.devforge.ai.LlmGateway;
import com.devforge.ai.LlmRequest;
import com.devforge.ai.LlmResponse;
import com.devforge.ai.PromptSanitizer;
import com.devforge.config.DevForgeProperties;
import com.devforge.domain.ChallengeTask;
import com.devforge.domain.PipelineRun;
import com.devforge.domain.RepositoryEntity;
import com.devforge.domain.TestSuiteEntity;
import com.devforge.repository.ChallengeTaskRepository;
import com.devforge.repository.TestSuiteRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Generates public and hidden test suites strictly from task specifications and pinned read-only repo metadata (FR-030..FR-034).
 * Never receives any reference solution patch (FR-032).
 */
@Service
public class TestGeneratorService {
    public record GeneratedTestFile(String path, String note, String content) {}

    private final LlmGateway llmGateway;
    private final TestSuiteRepository testSuiteRepository;
    private final ChallengeTaskRepository taskRepository;
    private final ObjectMapper objectMapper;
    private final DevForgeProperties properties;

    public TestGeneratorService(
            LlmGateway llmGateway,
            TestSuiteRepository testSuiteRepository,
            ChallengeTaskRepository taskRepository,
            ObjectMapper objectMapper,
            DevForgeProperties properties
    ) {
        this.llmGateway = llmGateway;
        this.testSuiteRepository = testSuiteRepository;
        this.taskRepository = taskRepository;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public TestSuiteEntity generateTests(
            PipelineRun run,
            RepositoryEntity repo,
            ChallengeTask task,
            LanguageAdapter.CodeMapResult codeMap
    ) {
        task.setState("TESTING");
        taskRepository.save(task);

        TestGenContext context = buildIsolatedContext(run, task, codeMap);
        String userPrompt = "Task: " + context.taskTitle()
                + "\nDescription: " + context.taskDescription()
                + "\nRequirements: " + context.requirements()
                + "\nAcceptanceCriteria: " + context.acceptanceCriteria()
                + "\nAffectedFiles: " + context.affectedFiles()
                + "\n" + PromptSanitizer.wrapUntrustedCode("pinned-signatures", context.readOnlyPublicSignatures());

        LlmResponse resp = llmGateway.generate(new LlmRequest(
                run.getId(), task.getId(), "TEST_GENERATOR", "test-generator-v1.md",
                "Generate public tests (mapping each acceptance criterion) and at least 3 hidden edge-case tests.",
                userPrompt, properties.getAi().getTemperature(), 3500
        ));

        try {
            JsonNode root = objectMapper.readTree(QualityRubricEvaluator.extractJson(resp.content()));
            List<GeneratedTestFile> publicTests = parseTestFiles(root.path("publicTests"), "criterion");
            List<GeneratedTestFile> hiddenTests = parseTestFiles(root.path("hiddenTests"), "edgeCase");

            int hiddenTestCount = countIndividualTests(hiddenTests);
            if (publicTests.isEmpty() || hiddenTestCount < 3) {
                task.setState("REJECTED");
                task.setRejectionReason("Generated test suite insufficient (public=" + publicTests.size() + ", hiddenTestMethods=" + hiddenTestCount + ")");
                taskRepository.save(task);
                return null;
            }

            List<Map<String, String>> criteriaMapping = new ArrayList<>();
            List<String> criteria = context.acceptanceCriteria();
            for (int i = 0; i < criteria.size(); i++) {
                String testFile = publicTests.get(i % publicTests.size()).path();
                criteriaMapping.add(Map.of("criterion", criteria.get(i), "testFile", testFile));
            }

            String runCmd = "python".equalsIgnoreCase(repo.getLanguage()) ? "pytest -q" : "mvn -o test";
            TestSuiteEntity suite = testSuiteRepository.findByTaskId(task.getId()).orElseGet(TestSuiteEntity::new);
            suite.setTaskId(task.getId());
            suite.setPublicTestsJson(objectMapper.writeValueAsString(publicTests));
            suite.setHiddenTestsJson(objectMapper.writeValueAsString(hiddenTests));
            suite.setCriteriaMappingJson(objectMapper.writeValueAsString(criteriaMapping));
            suite.setRunCommand(runCmd);
            suite.setPromptVersion(resp.promptVersion());
            return testSuiteRepository.save(suite);
        } catch (Exception ex) {
            task.setState("REJECTED");
            task.setRejectionReason("Test generation failed schema check: " + ex.getMessage());
            taskRepository.save(task);
            return null;
        }
    }

    public TestGenContext buildIsolatedContext(PipelineRun run, ChallengeTask task, LanguageAdapter.CodeMapResult codeMap) {
        try {
            List<String> reqs = objectMapper.readValue(task.getRequirementsJson(), new TypeReference<>() {});
            List<String> criteria = objectMapper.readValue(task.getAcceptanceCriteriaJson(), new TypeReference<>() {});
            List<String> files = objectMapper.readValue(task.getAffectedFilesJson(), new TypeReference<>() {});
            StringBuilder sigs = new StringBuilder();
            for (LanguageAdapter.CodeUnit u : codeMap.units()) {
                sigs.append(u.filePath()).append(" -> ").append(u.className())
                        .append(" methods=").append(u.methods()).append("\n");
            }
            return new TestGenContext(run.getId(), task.getId(), task.getTitle(), task.getDescription(),
                    reqs, criteria, files, sigs.toString());
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to build isolated TestGenContext", ex);
        }
    }

    private List<GeneratedTestFile> parseTestFiles(JsonNode arrayNode, String noteField) {
        List<GeneratedTestFile> list = new ArrayList<>();
        if (arrayNode != null && arrayNode.isArray()) {
            for (JsonNode n : arrayNode) {
                String path = n.path("path").asText("");
                String content = n.path("content").asText("");
                if (!path.isBlank() && !content.isBlank() && !path.contains("..")) {
                    list.add(new GeneratedTestFile(path, n.path(noteField).asText(""), content));
                }
            }
        }
        return list;
    }

    private static int countIndividualTests(List<GeneratedTestFile> files) {
        int count = 0;
        for (GeneratedTestFile f : files) {
            String c = f.content();
            int javaTests = c.split("@Test").length - 1;
            int pyTests = c.split("def test_").length - 1;
            count += Math.max(javaTests, pyTests);
        }
        return count;
    }
}
