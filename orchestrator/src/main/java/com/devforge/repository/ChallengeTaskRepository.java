package com.devforge.repository;

import com.devforge.domain.ChallengeTask;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ChallengeTaskRepository extends JpaRepository<ChallengeTask, UUID> {
    List<ChallengeTask> findByRunIdOrderByCreatedAtAsc(UUID runId);
    List<ChallengeTask> findByRunIdInOrderByCreatedAtDesc(Collection<UUID> runIds);
    List<ChallengeTask> findByStateOrderByCreatedAtDesc(String state);
    List<ChallengeTask> findAllByOrderByCreatedAtDesc();
}
