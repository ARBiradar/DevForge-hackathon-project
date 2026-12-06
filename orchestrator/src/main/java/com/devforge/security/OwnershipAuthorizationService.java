package com.devforge.security;

import com.devforge.domain.ChallengeTask;
import com.devforge.domain.PipelineRun;
import com.devforge.domain.RepositoryEntity;
import com.devforge.repository.ChallengeTaskRepository;
import com.devforge.repository.PipelineRunRepository;
import com.devforge.repository.RepositoryEntityRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Enforces multi-tenant object ownership and role-based access boundaries across
 * repositories, pipeline runs, challenge tasks, and exports (DF-SEC-009 / SEC-203).
 */
@Service
public class OwnershipAuthorizationService {
    private final RepositoryEntityRepository repoRepository;
    private final PipelineRunRepository runRepository;
    private final ChallengeTaskRepository taskRepository;

    public OwnershipAuthorizationService(
            RepositoryEntityRepository repoRepository,
            PipelineRunRepository runRepository,
            ChallengeTaskRepository taskRepository
    ) {
        this.repoRepository = repoRepository;
        this.runRepository = runRepository;
        this.taskRepository = taskRepository;
    }

    public boolean isAdmin(Authentication auth) {
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    public boolean isCurrentContextAdmin() {
        return isAdmin(SecurityContextHolder.getContext().getAuthentication());
    }

    public String currentUsername(Authentication auth) {
        return auth != null && auth.getName() != null ? auth.getName().trim() : "";
    }

    public RepositoryEntity requireRepositoryAccess(UUID repoId, String actor, boolean isAdmin) {
        RepositoryEntity repo = repoRepository.findById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Repository not found: " + repoId));
        assertOwnerOrAdmin(repo.getOwnerUsername(), actor, isAdmin, "repository");
        return repo;
    }

    public RepositoryEntity requireRepositoryAccess(UUID repoId, Authentication auth) {
        return requireRepositoryAccess(repoId, currentUsername(auth), isAdmin(auth));
    }

    public void assertRepositoryAccess(RepositoryEntity repo, String actor) {
        if (repo == null) {
            throw new IllegalArgumentException("Repository must not be null");
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = isAdmin(auth) || isInternalOperator(auth, actor);
        String effectiveActor = (auth != null && auth.getName() != null && !auth.getName().isBlank())
                ? auth.getName() : actor;
        assertOwnerOrAdmin(repo.getOwnerUsername(), effectiveActor, admin, "repository");
    }

    public PipelineRun requireRunAccess(UUID runId, Authentication auth) {
        return requireRunAccess(runId, currentUsername(auth), isAdmin(auth));
    }

    public PipelineRun requireRunAccess(UUID runId, String actor, boolean isAdmin) {
        PipelineRun run = runRepository.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException("Run not found: " + runId));
        if (isAdmin) {
            return run;
        }
        RepositoryEntity repo = repoRepository.findById(run.getRepositoryId())
                .orElseThrow(() -> new IllegalArgumentException("Repository not found: " + run.getRepositoryId()));
        boolean ownerMatch = actor != null && !actor.isBlank()
                && (actor.equals(repo.getOwnerUsername()) || actor.equals(run.getInitiatedBy()));
        if (!ownerMatch) {
            throw new AccessDeniedException("Forbidden: you do not own this pipeline run");
        }
        return run;
    }

    public ChallengeTask requireTaskAccess(UUID taskId, Authentication auth) {
        return requireTaskAccess(taskId, currentUsername(auth), isAdmin(auth));
    }

    public ChallengeTask requireTaskAccess(UUID taskId, String actor, boolean isAdmin) {
        ChallengeTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Task not found: " + taskId));
        if (!isAdmin) {
            requireRunAccess(task.getRunId(), actor, false);
        }
        return task;
    }

    public void assertTaskServiceAccess(ChallengeTask task, String actor) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = isAdmin(auth) || isInternalOperator(auth, actor);
        if (admin) {
            return;
        }
        String effectiveActor = (auth != null && auth.getName() != null && !auth.getName().isBlank())
                ? auth.getName() : actor;
        requireRunAccess(task.getRunId(), effectiveActor, false);
    }

    public void assertRunServiceAccess(PipelineRun run, String actor) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = isAdmin(auth) || isInternalOperator(auth, actor);
        if (admin) {
            return;
        }
        String effectiveActor = (auth != null && auth.getName() != null && !auth.getName().isBlank())
                ? auth.getName() : actor;
        requireRunAccess(run.getId(), effectiveActor, false);
    }

    private static void assertOwnerOrAdmin(String ownerUsername, String actor, boolean isAdmin, String resourceLabel) {
        if (isAdmin) {
            return;
        }
        if (actor == null || actor.isBlank() || ownerUsername == null || !ownerUsername.equals(actor)) {
            throw new AccessDeniedException("Forbidden: you do not own this " + resourceLabel);
        }
    }

    private static boolean isInternalOperator(Authentication auth, String actor) {
        // Non-web CLI / system execution without an HTTP Authentication context
        return auth == null && ("cli".equals(actor) || "system".equals(actor));
    }
}
