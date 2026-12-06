package com.devforge.api;

import com.devforge.api.dto.ApiDtos.*;
import com.devforge.domain.ChallengeTask;
import com.devforge.domain.PipelineRun;
import com.devforge.domain.RepositoryEntity;
import com.devforge.ingestion.RepoIngestionService;
import com.devforge.pipeline.PipelineOrchestratorService;
import com.devforge.repository.ChallengeTaskRepository;
import com.devforge.repository.PipelineRunRepository;
import com.devforge.repository.RepositoryEntityRepository;
import com.devforge.security.OwnershipAuthorizationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.*;

@RestController
@RequestMapping("/api/v1/repositories")
public class RepositoryController {
    public record IngestGitRequest(@NotBlank String sourceUrl, String branch, String commitHash) {}

    public record StartRunRequest(
            @Min(1) @Max(20) Integer taskCount,
            List<String> taskTypes,
            @DecimalMin("0.01") @DecimalMax("500.00") BigDecimal budgetCapUsd,
            @Min(1) @Max(5) Integer maxRepairAttempts,
            @DecimalMin("0.0") @DecimalMax("100.0") Double mutationThreshold,
            @DecimalMin("0.1") @DecimalMax("1.0") Double similarityThreshold,
            Boolean requireHumanReview,
            Boolean sync
    ) {}

    private final RepositoryEntityRepository repoRepository;
    private final PipelineRunRepository runRepository;
    private final ChallengeTaskRepository taskRepository;
    private final RepoIngestionService ingestionService;
    private final PipelineOrchestratorService orchestrator;
    private final OwnershipAuthorizationService authz;

    public RepositoryController(
            RepositoryEntityRepository repoRepository,
            PipelineRunRepository runRepository,
            ChallengeTaskRepository taskRepository,
            RepoIngestionService ingestionService,
            PipelineOrchestratorService orchestrator,
            OwnershipAuthorizationService authz
    ) {
        this.repoRepository = repoRepository;
        this.runRepository = runRepository;
        this.taskRepository = taskRepository;
        this.ingestionService = ingestionService;
        this.orchestrator = orchestrator;
        this.authz = authz;
    }

    @GetMapping
    public List<RepositorySummaryDto> list(Authentication auth) {
        boolean isAdmin = authz.isAdmin(auth);
        List<RepositoryEntity> repos = isAdmin
                ? repoRepository.findAllByOrderByCreatedAtDesc()
                : repoRepository.findByOwnerUsernameOrderByCreatedAtDesc(authz.currentUsername(auth));
        Set<UUID> allowedRepoIds = new HashSet<>();
        for (RepositoryEntity r : repos) {
            allowedRepoIds.add(r.getId());
        }
        Map<UUID, UUID> runToRepo = new HashMap<>();
        List<PipelineRun> runs = isAdmin || allowedRepoIds.isEmpty()
                ? (isAdmin ? runRepository.findAll() : List.of())
                : runRepository.findByRepositoryIdInOrderByStartedAtDesc(allowedRepoIds);
        for (PipelineRun run : runs) {
            runToRepo.put(run.getId(), run.getRepositoryId());
        }
        Map<UUID, Map<String, Long>> repoStateCounts = new HashMap<>();
        List<ChallengeTask> tasks = isAdmin
                ? taskRepository.findAll()
                : (runToRepo.isEmpty() ? List.of() : taskRepository.findByRunIdInOrderByCreatedAtDesc(runToRepo.keySet()));
        for (ChallengeTask t : tasks) {
            UUID repoId = runToRepo.get(t.getRunId());
            if (repoId != null) {
                repoStateCounts.computeIfAbsent(repoId, k -> new LinkedHashMap<>())
                        .merge(t.getState(), 1L, Long::sum);
            }
        }

        List<RepositorySummaryDto> out = new ArrayList<>();
        for (RepositoryEntity r : repos) {
            Map<String, Long> stateCounts = repoStateCounts.getOrDefault(r.getId(), Map.of());
            out.add(RepositorySummaryDto.from(r, stateCounts));
        }
        return out;
    }

    @PostMapping("/ingest/git")
    @ResponseStatus(HttpStatus.CREATED)
    public RepositoryDetailDto ingestGit(@Valid @RequestBody IngestGitRequest request, Authentication auth) {
        return RepositoryDetailDto.from(
                ingestionService.ingestGit(request.sourceUrl(), request.branch(), request.commitHash(), auth.getName()));
    }

    @PostMapping("/ingest/zip")
    @ResponseStatus(HttpStatus.CREATED)
    public RepositoryDetailDto ingestZip(@RequestParam("file") MultipartFile file, Authentication auth) {
        return RepositoryDetailDto.from(ingestionService.ingestZip(file, auth.getName()));
    }

    @GetMapping("/{id}")
    public RepositoryDetailDto get(@PathVariable UUID id, Authentication auth) {
        return RepositoryDetailDto.from(authz.requireRepositoryAccess(id, auth));
    }

    @PostMapping("/{id}/analyze")
    public RepositoryDetailDto analyze(@PathVariable UUID id, Authentication auth) {
        authz.requireRepositoryAccess(id, auth);
        return RepositoryDetailDto.from(orchestrator.analyzeRepository(id, auth.getName()));
    }

    @PostMapping("/{id}/runs")
    public ResponseEntity<PipelineRunDto> startRun(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) StartRunRequest req,
            Authentication auth
    ) {
        authz.requireRepositoryAccess(id, auth);
        PipelineOrchestratorService.RunConfig cfg = new PipelineOrchestratorService.RunConfig(
                req != null && req.taskCount() != null ? req.taskCount() : 4,
                req != null && req.taskTypes() != null ? req.taskTypes() : List.of("FEATURE", "BUG_FIX", "CODE_IMPROVEMENT"),
                req != null && req.budgetCapUsd() != null ? req.budgetCapUsd() : new BigDecimal("5.00"),
                req != null && req.maxRepairAttempts() != null ? req.maxRepairAttempts() : 3,
                req != null && req.mutationThreshold() != null ? req.mutationThreshold() : 70.0,
                req != null && req.similarityThreshold() != null ? req.similarityThreshold() : 0.80,
                req != null && Boolean.TRUE.equals(req.requireHumanReview())
        );
        if (req != null && Boolean.TRUE.equals(req.sync())) {
            return ResponseEntity.ok(PipelineRunDto.from(orchestrator.runPipelineSync(id, cfg, auth.getName(), null)));
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(PipelineRunDto.from(orchestrator.startRunAsync(id, cfg, auth.getName())));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, Authentication auth) {
        orchestrator.deleteRepository(id, auth.getName());
    }
}
