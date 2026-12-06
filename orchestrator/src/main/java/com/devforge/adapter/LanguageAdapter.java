package com.devforge.adapter;

import java.nio.file.Path;
import java.util.List;

/**
 * Language-agnostic adapter contract (ARC-001, ARC-006).
 * Orchestrator depends strictly on this interface.
 */
public interface LanguageAdapter {
    record DetectionResult(String language, String framework, String buildTool, String runtimeVersion, String testFramework, List<String> dependencies) {}
    record CodeUnit(String filePath, String packageOrModule, String className, String stereotype, List<String> endpoints, List<String> methods, List<String> imports, int lineCount) {}
    record CodeMapResult(int totalFiles, int parsedFiles, double parseCoverageRatio, int totalLines, List<CodeUnit> units) {}
    record TestExecutionResult(boolean success, int passedCount, int failedCount, long durationMs, String output, String sandboxMode, String imageDigest, String runCommand) {}
    record CoverageResult(double lineCoveragePercent, String source) {}
    record MutationResult(int totalMutants, int killedMutants, int survivedMutants, double mutationScore, String toolUsed) {}

    String language();
    boolean supports(Path repoRoot);
    DetectionResult detect(Path repoRoot);
    void prepareDependencies(Path repoRoot);
    TestExecutionResult build(Path repoRoot);
    TestExecutionResult runTests(Path repoRoot);
    default TestExecutionResult runFilteredTests(Path repoRoot, List<String> testPaths) {
        return runTests(repoRoot);
    }
    CoverageResult collectCoverage(Path repoRoot);
    MutationResult runMutationTests(Path repoRoot, List<String> targetFiles);
    default MutationResult runMutationTests(Path repoRoot, List<String> targetFiles, List<String> testPaths) {
        return runMutationTests(repoRoot, targetFiles);
    }
    CodeMapResult listCodeUnits(Path repoRoot);
    String schemaVersion();
}
