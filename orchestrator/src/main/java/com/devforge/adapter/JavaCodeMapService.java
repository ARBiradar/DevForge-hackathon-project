package com.devforge.adapter;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.RecordDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Builds structural Java 21 / Spring code maps using JavaParser (FR-005).
 */
@Service
public class JavaCodeMapService {
    private static final Set<String> STEREOTYPES = Set.of(
            "RestController", "Controller", "Service", "Repository", "Entity", "Component", "SpringBootApplication"
    );
    private static final Set<String> MAPPING_ANNOTATIONS = Set.of(
            "RequestMapping", "GetMapping", "PostMapping", "PutMapping", "PatchMapping", "DeleteMapping"
    );

    private final JavaParser javaParser;

    public JavaCodeMapService() {
        ParserConfiguration config = new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        this.javaParser = new JavaParser(config);
    }

    public LanguageAdapter.CodeMapResult analyze(Path repoRoot) {
        List<Path> javaFiles = findJavaFiles(repoRoot);
        List<LanguageAdapter.CodeUnit> units = new ArrayList<>();
        int parsed = 0;
        int totalLines = 0;
        int mainCount = 0;

        for (Path file : javaFiles) {
            String rel = repoRoot.relativize(file).toString().replace("\\", "/");
            if (rel.contains("/src/test/") || rel.startsWith("src/test/")) {
                continue;
            }
            mainCount++;
            try {
                String content = Files.readString(file);
                int lines = content.split("\\R", -1).length;
                totalLines += lines;
                ParseResult<CompilationUnit> result = javaParser.parse(content);
                if (!result.isSuccessful() || result.getResult().isEmpty()) {
                    continue;
                }
                CompilationUnit cu = result.getResult().get();
                parsed++;
                String pkg = cu.getPackageDeclaration().map(pd -> pd.getNameAsString()).orElse("");
                List<String> imports = cu.getImports().stream().map(id -> id.getNameAsString()).toList();

                for (ClassOrInterfaceDeclaration cls : cu.findAll(ClassOrInterfaceDeclaration.class)) {
                    String stereotype = cls.getAnnotations().stream()
                            .map(a -> a.getName().getIdentifier())
                            .filter(STEREOTYPES::contains)
                            .findFirst()
                            .orElse("CLASS");
                    List<String> methods = cls.getMethods().stream()
                            .filter(m -> m.isPublic() || !m.getAnnotations().isEmpty())
                            .map(MethodDeclaration::getNameAsString)
                            .toList();
                    List<String> endpoints = extractEndpoints(cls);
                    units.add(new LanguageAdapter.CodeUnit(rel, pkg, cls.getNameAsString(), stereotype, endpoints, methods, imports, lines));
                }
                for (RecordDeclaration rec : cu.findAll(RecordDeclaration.class)) {
                    List<String> methods = rec.getMethods().stream()
                            .map(MethodDeclaration::getNameAsString)
                            .toList();
                    units.add(new LanguageAdapter.CodeUnit(rel, pkg, rec.getNameAsString(), "RECORD", List.of(), methods, imports, lines));
                }
            } catch (Exception ignored) {
            }
        }
        double ratio = mainCount == 0 ? 0.0 : (double) parsed / mainCount;
        return new LanguageAdapter.CodeMapResult(mainCount, parsed, Math.round(ratio * 10000.0) / 10000.0, totalLines, units);
    }

    private List<String> extractEndpoints(ClassOrInterfaceDeclaration cls) {
        List<String> endpoints = new ArrayList<>();
        String base = cls.getAnnotations().stream()
                .filter(a -> a.getName().getIdentifier().equals("RequestMapping"))
                .map(AnnotationExpr::toString)
                .findFirst().orElse("");
        for (MethodDeclaration m : cls.getMethods()) {
            for (AnnotationExpr ann : m.getAnnotations()) {
                if (MAPPING_ANNOTATIONS.contains(ann.getName().getIdentifier())) {
                    endpoints.add((base.isEmpty() ? "" : base + " -> ") + ann + " " + m.getNameAsString());
                }
            }
        }
        return endpoints;
    }

    private List<Path> findJavaFiles(Path root) {
        List<Path> result = new ArrayList<>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    String name = dir.getFileName() != null ? dir.getFileName().toString() : "";
                    if (name.equals(".git") || name.equals("target")) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (file.getFileName().toString().endsWith(".java")) {
                        result.add(file);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
        }
        return result;
    }
}
