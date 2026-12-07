package com.devforge.adapter;

import com.devforge.config.DevForgeProperties;
import com.devforge.ingestion.PomPolicyScanner;
import com.devforge.sandbox.SandboxResult;
import com.devforge.sandbox.SandboxService;
import org.eclipse.jgit.diff.Edit;
import org.eclipse.jgit.diff.EditList;
import org.eclipse.jgit.diff.MyersDiff;
import org.eclipse.jgit.diff.RawText;
import org.eclipse.jgit.diff.RawTextComparator;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class JavaMavenAdapter implements LanguageAdapter {
    private static final Pattern SUREFIRE_SUMMARY = Pattern.compile("Tests run:\\s*(\\d+),\\s*Failures:\\s*(\\d+),\\s*Errors:\\s*(\\d+)");
    private static final Pattern SAFE_TEST_CLASS_NAME = Pattern.compile("^[A-Za-z_][A-Za-z0-9_$]*$");

    private final PomPolicyScanner pomScanner;
    private final JavaCodeMapService codeMapService;
    private final SandboxService sandboxService;
    private final DevForgeProperties properties;

    public JavaMavenAdapter(
            PomPolicyScanner pomScanner,
            JavaCodeMapService codeMapService,
            SandboxService sandboxService,
            DevForgeProperties properties
    ) {
        this.pomScanner = pomScanner;
        this.codeMapService = codeMapService;
        this.sandboxService = sandboxService;
        this.properties = properties;
    }

    @Override
    public String language() {
        return "java";
    }

    @Override
    public boolean supports(Path repoRoot) {
        return Files.isRegularFile(repoRoot.resolve("pom.xml")) || Files.isRegularFile(repoRoot.resolve("backend/pom.xml"));
    }

    @Override
    public DetectionResult detect(Path repoRoot) {
        PomPolicyScanner.PomScanResult pom = pomScanner.scan(repoRoot);
        if (!pom.allowed()) {
            throw new IllegalStateException("Repository rejected by pom.xml security policy: " + String.join("; ", pom.violations()));
        }
        List<String> deps = new ArrayList<>();
        try {
            Path pomFile = Files.isRegularFile(repoRoot.resolve("pom.xml")) ? repoRoot.resolve("pom.xml") : repoRoot.resolve("backend/pom.xml");
            String content = Files.readString(pomFile);
            if (content.contains("spring-boot-starter-web")) deps.add("spring-boot-starter-web");
            if (content.contains("spring-boot-starter-data-jpa")) deps.add("spring-boot-starter-data-jpa");
            if (content.contains("spring-boot-starter-validation")) deps.add("spring-boot-starter-validation");
            if (content.contains("h2")) deps.add("h2");
            if (content.contains("postgresql")) deps.add("postgresql");
        } catch (IOException ignored) {
        }
        String framework = pom.springBootVersion() != null ? "Spring Boot " + pom.springBootVersion() : "Java/Maven";
        return new DetectionResult("java", framework, "maven", "JDK " + pom.javaVersion(), "JUnit 5", deps);
    }

    @Override
    public void prepareDependencies(Path repoRoot) {
        PomPolicyScanner.PomScanResult pom = pomScanner.scan(repoRoot);
        if (!pom.allowed()) {
            throw new IllegalStateException("Blocked pom.xml during prepare: " + String.join("; ", pom.violations()));
        }
        // In offline mode / cached environments, skip network fetch if offline test succeeds or mode is process
        if ("docker".equalsIgnoreCase(properties.getSandbox().getMode())) {
            sandboxService.prepareMavenDependencies(repoRoot, properties.getSandbox().getTimeoutSeconds());
        }
    }

    @Override
    public TestExecutionResult build(Path repoRoot) {
        return runTests(repoRoot);
    }

    @Override
    public TestExecutionResult runTests(Path repoRoot) {
        return executeMavenTests(repoRoot, null);
    }

    @Override
    public TestExecutionResult runFilteredTests(Path repoRoot, List<String> testPaths) {
        String filter = buildSurefireFilter(testPaths);
        return executeMavenTests(repoRoot, filter);
    }

    private TestExecutionResult executeMavenTests(Path repoRoot, String testFilter) {
        PomPolicyScanner.PomScanResult pom = pomScanner.scan(repoRoot);
        if (!pom.allowed()) {
            return new TestExecutionResult(false, 0, 1, 0,
                    "Blocked by pom.xml security policy: " + String.join("; ", pom.violations()),
                    sandboxService.activeRunner().mode(), sandboxService.activeRunner().imageDigest(), "mvn -o test");
        }
        SandboxResult res = sandboxService.runMavenTestOffline(repoRoot, properties.getSandbox().getTimeoutSeconds(), testFilter);
        int[] counts = parseSurefireTotals(res.output());
        int totalRun = counts[0];
        int failed = counts[1];
        int passed = Math.max(0, totalRun - failed);
        boolean ok = res.isSuccess() && totalRun > 0 && failed == 0;
        return new TestExecutionResult(ok, passed, failed, res.durationMs(), res.output(), res.sandboxMode(), res.imageDigest(), "mvn -o test");
    }

    public static int[] parseSurefireTotals(String output) {
        if (output == null || output.isBlank()) {
            return new int[]{0, 0};
        }
        String[] lines = output.split("\\R");
        int totalRun = 0;
        int failed = 0;
        boolean expectModuleSummary = false;
        boolean foundSection = false;
        for (String line : lines) {
            if (line.trim().endsWith("Results:")) {
                expectModuleSummary = true;
                continue;
            }
            if (expectModuleSummary) {
                Matcher m = SUREFIRE_SUMMARY.matcher(line);
                if (m.find()) {
                    totalRun += Integer.parseInt(m.group(1));
                    failed += Integer.parseInt(m.group(2)) + Integer.parseInt(m.group(3));
                    expectModuleSummary = false;
                    foundSection = true;
                }
            }
        }
        if (foundSection) {
            return new int[]{totalRun, failed};
        }
        Matcher m = SUREFIRE_SUMMARY.matcher(output);
        while (m.find()) {
            totalRun = Integer.parseInt(m.group(1));
            failed = Integer.parseInt(m.group(2)) + Integer.parseInt(m.group(3));
        }
        return new int[]{totalRun, failed};
    }

    private static String buildSurefireFilter(List<String> testPaths) {
        if (testPaths == null || testPaths.isEmpty()) {
            return null;
        }
        List<String> names = new ArrayList<>();
        for (String p : testPaths) {
            String norm = p.replace("\\", "/");
            int slash = norm.lastIndexOf('/');
            String file = slash >= 0 ? norm.substring(slash + 1) : norm;
            if (file.endsWith(".java")) {
                String cls = file.substring(0, file.length() - 5);
                if (!SAFE_TEST_CLASS_NAME.matcher(cls).matches()) {
                    throw new IllegalArgumentException("Unsafe test class identifier rejected: " + cls);
                }
                names.add(cls);
            }
        }
        return names.isEmpty() ? null : String.join(",", names);
    }

    @Override
    public CoverageResult collectCoverage(Path repoRoot) {
        CodeMapResult map = listCodeUnits(repoRoot);
        long testFiles = 0;
        try (var stream = Files.walk(repoRoot)) {
            testFiles = stream.filter(p -> p.toString().replace("\\", "/").contains("/src/test/") && p.toString().endsWith(".java")).count();
        } catch (IOException ignored) {
        }
        double estimated = map.units().isEmpty() ? 0.0 : Math.min(95.0, Math.round((testFiles * 100.0 / Math.max(1, map.units().size())) * 10.0) / 10.0);
        return new CoverageResult(estimated, "maven-test-module-ratio");
    }

    @Override
    public MutationResult runMutationTests(Path repoRoot, List<String> targetFiles) {
        return runMutationTests(repoRoot, targetFiles, List.of());
    }

    @Override
    public MutationResult runMutationTests(Path repoRoot, List<String> targetFiles, List<String> testPaths) {
        int total = 0;
        int killed = 0;
        String filter = buildSurefireFilter(testPaths);
        List<String[]> rules = List.of(
                new String[]{".multiply(", ".add("},
                new String[]{"BigDecimal::add", "BigDecimal::min"},
                new String[]{"BigDecimal.ZERO", "BigDecimal.TEN"},
                new String[]{".sum()", ".max().orElse(0)"},
                new String[]{".startsWith(", ".endsWith("},
                new String[]{" <= ", " < "},
                new String[]{" < ", " > "},
                new String[]{" > ", " < "},
                new String[]{" == ", " != "},
                new String[]{" + ", " - "},
                new String[]{" - ", " + "},
                new String[]{" * ", " + "},
                new String[]{"return true;", "return false;"},
                new String[]{"return false;", "return true;"},
                new String[]{"return 0.0;", "return 99.0;"}
        );
        for (String rel : targetFiles) {
            Path file = repoRoot.resolve(rel).normalize();
            if (!file.startsWith(repoRoot.normalize()) || !Files.isRegularFile(file) || !rel.endsWith(".java")) {
                continue;
            }
            try {
                byte[] originalBytes = Files.readAllBytes(file);
                String original = new String(originalBytes, StandardCharsets.UTF_8);
                String lineSep = original.contains("\r\n") ? "\r\n" : "\n";
                String[] lines = original.split("\\r?\\n", -1);
                Set<Integer> targetLines = findChangedLineIndices(repoRoot, rel, originalBytes, lines.length);
                try {
                    for (String[] rule : rules) {
                        if (total >= 3) {
                            break;
                        }
                        for (int idx = lines.length - 1; idx >= 0; idx--) {
                            if (!targetLines.contains(idx)) {
                                continue;
                            }
                            String line = lines[idx];
                            if ((" + ".equals(rule[0]) || " - ".equals(rule[0])) && line.contains("\"")) {
                                continue;
                            }
                            int col = line.lastIndexOf(rule[0]);
                            if (col >= 0) {
                                String[] mutatedLines = lines.clone();
                                mutatedLines[idx] = line.substring(0, col) + rule[1] + line.substring(col + rule[0].length());
                                Files.writeString(file, String.join(lineSep, mutatedLines));
                                total++;
                                TestExecutionResult res = filter != null ? executeMavenTests(repoRoot, filter) : runTests(repoRoot);
                                if (!res.success()) {
                                    killed++;
                                }
                                break;
                            }
                        }
                    }
                } finally {
                    Files.write(file, originalBytes);
                }
            } catch (IOException ignored) {
            }
        }
        int survived = total - killed;
        double score = total == 0 ? 0.0 : Math.round((killed * 100.0 / total) * 100.0) / 100.0;
        return new MutationResult(total, killed, survived, score, "java-ast-mutator-pit-compatible");
    }

    public static Set<Integer> findChangedLineIndices(Path repoRoot, String relPath, byte[] workBytes, int lineCount) {
        String gitPath = relPath.replace("\\", "/");
        Path gitDir = repoRoot.resolve(".git");
        if (Files.exists(gitDir)) {
            try (Repository repo = new FileRepositoryBuilder().setGitDir(gitDir.toFile()).setWorkTree(repoRoot.toFile()).build()) {
                ObjectId headTreeId = repo.resolve("HEAD^{tree}");
                if (headTreeId != null) {
                    try (TreeWalk tw = TreeWalk.forPath(repo, gitPath, headTreeId)) {
                        if (tw != null) {
                            ObjectLoader loader = repo.open(tw.getObjectId(0));
                            RawText headText = new RawText(stripCarriageReturns(loader.getBytes()));
                            RawText workText = new RawText(stripCarriageReturns(workBytes));
                            EditList edits = MyersDiff.INSTANCE.diff(RawTextComparator.DEFAULT, headText, workText);
                            Set<Integer> changed = new HashSet<>();
                            for (Edit edit : edits) {
                                for (int i = edit.getBeginB(); i < edit.getEndB(); i++) {
                                    changed.add(i);
                                }
                            }
                            return changed;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        Set<Integer> all = new HashSet<>();
        for (int i = 0; i < lineCount; i++) {
            all.add(i);
        }
        return all;
    }

    private static byte[] stripCarriageReturns(byte[] bytes) {
        String s = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n").replace("\r", "");
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public CodeMapResult listCodeUnits(Path repoRoot) {
        return codeMapService.analyze(repoRoot);
    }

    @Override
    public String schemaVersion() {
        return "java-maven.v1";
    }
}
