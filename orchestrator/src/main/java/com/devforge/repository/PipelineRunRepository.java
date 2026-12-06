package com.devforge.repository;

import com.devforge.domain.PipelineRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface PipelineRunRepository extends JpaRepository<PipelineRun, UUID> {
    List<PipelineRun> findByRepositoryIdOrderByStartedAtDesc(UUID repositoryId);
    List<PipelineRun> findAllByOrderByStartedAtDesc();
    List<PipelineRun> findByRepositoryIdInOrderByStartedAtDesc(Collection<UUID> repositoryIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PipelineRun r SET r.totalCostUsd = r.totalCostUsd + :delta WHERE r.id = :id")
    int addSpendAtomically(@Param("id") UUID id, @Param("delta") BigDecimal delta);
}
