package com.devforge.api;

import com.devforge.api.dto.ApiDtos.*;
import com.devforge.domain.PipelineRun;
import com.devforge.domain.RepositoryEntity;
import com.devforge.pipeline.PipelineOrchestratorService;
import com.devforge.repository.ChallengeTaskRepository;
import com.devforge.repository.LlmCallLogRepository;
import com.devforge.repository.PipelineRunRepository;
import com.devforge.repository.RepositoryEntityRepository;
import com.devforge.repository.SimilarityEdgeRepository;
import com.devforge.security.OwnershipAuthorizationService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/runs")
public class RunController {
    private final PipelineRunRepository runRepository;
    private final RepositoryEntityRepository repoRepository;
    private final ChallengeTaskRepository taskRepository;
    private final SimilarityEdgeRepository similarityRepository;
    private final LlmCallLogRepository llmCallLogRepository;
    private final PipelineOrchestratorService orchestrator;
    private final OwnershipAuthorizationService authz;

    public RunController(
            PipelineRunRepository runRepository,
            RepositoryEntityRepository repoRepository,
            ChallengeTaskRepository taskRepository,
            SimilarityEdgeRepository similarityRepository,
            LlmCallLogRepository llmCallLogRepository,
            PipelineOrchestratorService orchestrator,
            OwnershipAuthorizationService authz
    ) {
        this.runRepository = runRepository;
        this.repoRepository = repoRepository;
        this.taskRepository = taskRepository;
        this.similarityRepository = similarityRepository;
        this.llmCallLogRepository = llmCallLogRepository;
        this.orchestrator = orchestrator;
        this.authz = authz;
    }

    @GetMapping
    public List<PipelineRunDto> list(Authentication auth) {
        List<PipelineRun> raw;
        if (authz.isAdmin(auth)) {
            raw = runRepository.findAllByOrderByStartedAtDesc();
        } else {
            String actor = authz.currentUsername(auth);
            List<UUID> ownedRepoIds = repoRepository.findByOwnerUsernameOrderByCreatedAtDesc(actor).stream()
                    .map(RepositoryEntity::getId)
                    .toList();
            raw = ownedRepoIds.isEmpty() ? List.of() : runRepository.findByRepositoryIdInOrderByStartedAtDesc(ownedRepoIds);
        }
        return raw.stream().map(PipelineRunDto::from).toList();
    }

    @GetMapping("/{id}")
    public Map<String, Object> detail(@PathVariable UUID id, Authentication auth) {
        PipelineRun run = authz.requireRunAccess(id, auth);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("run", PipelineRunDto.from(run));
        out.put("tasks", taskRepository.findByRunIdOrderByCreatedAtAsc(id).stream().map(ChallengeTaskDto::from).toList());
        out.put("similarityEdges", similarityRepository.findByRunId(id).stream().map(SimilarityEdgeDto::from).toList());
        out.put("llmCalls", llmCallLogRepository.findByRunIdOrderByCreatedAtAsc(id).stream().map(LlmCallLogDto::from).toList());
        return out;
    }

    @PostMapping("/{id}/resume")
    public PipelineRunDto resume(@PathVariable UUID id, Authentication auth) {
        authz.requireRunAccess(id, auth);
        return PipelineRunDto.from(orchestrator.resumeRun(id, auth.getName()));
    }
}
