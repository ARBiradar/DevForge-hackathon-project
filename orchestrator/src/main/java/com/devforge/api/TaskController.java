package com.devforge.api;

import com.devforge.api.dto.ApiDtos.*;
import com.devforge.config.DevForgeProperties;
import com.devforge.domain.*;
import com.devforge.pipeline.ChallengePackageService;
import com.devforge.repository.*;
import com.devforge.security.AuditService;
import com.devforge.security.OwnershipAuthorizationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {
    public record ApprovalRequest(boolean approved, String reason) {}

    private final ChallengeTaskRepository taskRepository;
    private final SolutionRepository solutionRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final ValidationReportRepository reportRepository;
    private final ChallengePackageRepository packageRepository;
    private final SimilarityEdgeRepository similarityRepository;
    private final ChallengePackageService packageService;
    private final AuditService auditService;
    private final DevForgeProperties properties;
    private final ObjectMapper objectMapper;
    private final OwnershipAuthorizationService authz;
    private final RepositoryEntityRepository repoRepository;
    private final PipelineRunRepository runRepository;

    public TaskController(
            ChallengeTaskRepository taskRepository,
            SolutionRepository solutionRepository,
            TestSuiteRepository testSuiteRepository,
            ValidationReportRepository reportRepository,
            ChallengePackageRepository packageRepository,
            SimilarityEdgeRepository similarityRepository,
            ChallengePackageService packageService,
            AuditService auditService,
            DevForgeProperties properties,
            ObjectMapper objectMapper,
            OwnershipAuthorizationService authz,
            RepositoryEntityRepository repoRepository,
            PipelineRunRepository runRepository
    ) {
        this.taskRepository = taskRepository;
        this.solutionRepository = solutionRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.reportRepository = reportRepository;
        this.packageRepository = packageRepository;
        this.similarityRepository = similarityRepository;
        this.packageService = packageService;
        this.auditService = auditService;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.authz = authz;
        this.repoRepository = repoRepository;
        this.runRepository = runRepository;
    }

    @GetMapping
    public List<ChallengeTaskDto> list(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String difficulty,
            @RequestParam(required = false) UUID runId,
            Authentication auth
    ) {
        boolean isAdmin = authz.isAdmin(auth);
        List<ChallengeTask> base;
        if (runId != null) {
            authz.requireRunAccess(runId, auth);
            base = taskRepository.findByRunIdOrderByCreatedAtAsc(runId);
        } else if (isAdmin) {
            base = taskRepository.findAllByOrderByCreatedAtDesc();
        } else {
            List<UUID> ownedRepoIds = repoRepository.findByOwnerUsernameOrderByCreatedAtDesc(authz.currentUsername(auth)).stream()
                    .map(RepositoryEntity::getId)
                    .toList();
            List<UUID> ownedRunIds = ownedRepoIds.isEmpty()
                    ? List.of()
                    : runRepository.findByRepositoryIdInOrderByStartedAtDesc(ownedRepoIds).stream()
                    .map(PipelineRun::getId)
                    .toList();
            base = ownedRunIds.isEmpty() ? List.of() : taskRepository.findByRunIdInOrderByCreatedAtDesc(ownedRunIds);
        }
        return base.stream()
                .filter(t -> state == null || state.isBlank() || t.getState().equalsIgnoreCase(state))
                .filter(t -> type == null || type.isBlank() || t.getTaskType().equalsIgnoreCase(type))
                .filter(t -> difficulty == null || difficulty.isBlank() || t.getDifficultyLabel().equalsIgnoreCase(difficulty))
                .map(ChallengeTaskDto::from)
                .toList();
    }

    @GetMapping("/{id}")
    public Map<String, Object> detail(
            @PathVariable UUID id,
            @RequestParam(required = false, defaultValue = "false") boolean includeReview,
            Authentication auth
    ) {
        boolean isAdmin = authz.isAdmin(auth);
        if (includeReview && !isAdmin) {
            throw new AccessDeniedException("Forbidden: only ADMIN may retrieve hidden tests and reference solutions");
        }
        ChallengeTask task = authz.requireTaskAccess(id, auth);
        boolean includePrivileged = isAdmin && includeReview;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("task", ChallengeTaskDto.from(task));
        out.put("solution", SolutionDto.from(solutionRepository.findByTaskId(id).orElse(null), includePrivileged));
        out.put("testSuite", TestSuiteDto.from(testSuiteRepository.findByTaskId(id).orElse(null), includePrivileged, objectMapper));
        out.put("validationReports", reportRepository.findByTaskIdOrderByCreatedAtDesc(id).stream()
                .map(ValidationReportDto::from).toList());
        out.put("packageInfo", ChallengePackageDto.from(packageRepository.findByTaskId(id).orElse(null)));
        out.put("similarityMatches", similarityRepository.findByRunId(task.getRunId()).stream()
                .filter(e -> e.getTaskAId().equals(task.getExternalTaskId()) || e.getTaskBId().equals(task.getExternalTaskId()))
                .map(SimilarityEdgeDto::from)
                .toList());
        return out;
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ChallengeTaskDto approve(@PathVariable UUID id, @RequestBody ApprovalRequest req, Authentication auth) {
        ChallengeTask task = taskRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Task not found: " + id));
        if (!"AWAITING_APPROVAL".equals(task.getState())) {
            throw new IllegalStateException("Task is not awaiting approval: " + task.getState());
        }
        if (req.approved()) {
            task.setState("GENERATED");
        } else {
            task.setState("REJECTED");
            task.setRejectionReason(req.reason() != null && !req.reason().isBlank() ? req.reason() : "Rejected at human review checkpoint");
        }
        ChallengeTask saved = taskRepository.save(task);
        String auditJson = "{\"approved\":" + req.approved() + "}";
        try {
            auditJson = objectMapper.writeValueAsString(Map.of("approved", req.approved()));
        } catch (Exception ignored) {
        }
        auditService.record(auth.getName(), req.approved() ? "TASK_APPROVED" : "TASK_REJECTED",
                "CHALLENGE_TASK", id.toString(), auditJson);
        return ChallengeTaskDto.from(saved);
    }

    @PostMapping("/{id}/publish")
    public ChallengePackageDto publish(@PathVariable UUID id, Authentication auth) {
        authz.requireTaskAccess(id, auth);
        return ChallengePackageDto.from(packageService.publishTask(id, auth.getName()));
    }

    @PostMapping("/{id}/reproduce")
    public ValidationReportDto reproduce(@PathVariable UUID id, Authentication auth) {
        authz.requireTaskAccess(id, auth);
        return ValidationReportDto.from(packageService.reproduce(id, auth.getName()));
    }

    @GetMapping("/{id}/export/full")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Resource> exportFull(@PathVariable UUID id, Authentication auth) {
        authz.requireTaskAccess(id, auth);
        ChallengePackageEntity pkg = packageRepository.findByTaskId(id)
                .orElseThrow(() -> new IllegalArgumentException("Challenge package not found for task: " + id));
        return zipResponse(pkg.getFullZipPath(), "challenge-" + id + "-full.zip");
    }

    @GetMapping("/{id}/export/public")
    public ResponseEntity<Resource> exportPublic(@PathVariable UUID id, Authentication auth) throws Exception {
        authz.requireTaskAccess(id, auth);
        ChallengePackageEntity pkg = packageRepository.findByTaskId(id)
                .orElseThrow(() -> new IllegalArgumentException("Challenge package not found for task: " + id));
        packageService.verifyPublicZipClean(java.nio.file.Path.of(pkg.getPublicZipPath()));
        return zipResponse(pkg.getPublicZipPath(), "challenge-" + id + "-public.zip");
    }

    private ResponseEntity<Resource> zipResponse(String path, String filename) {
        try {
            java.nio.file.Path storageRoot = java.nio.file.Path.of(properties.getStorage().getRootDir()).toAbsolutePath().normalize();
            java.nio.file.Path realRoot = java.nio.file.Files.exists(storageRoot) ? storageRoot.toRealPath() : storageRoot;
            java.nio.file.Path file = java.nio.file.Path.of(path).toAbsolutePath().normalize();
            if (!java.nio.file.Files.isRegularFile(file) || !file.toRealPath().startsWith(realRoot)) {
                throw new IllegalArgumentException("Export archive missing or outside approved storage root");
            }
            FileSystemResource res = new FileSystemResource(file);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(res);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid export archive path", ex);
        }
    }
}
