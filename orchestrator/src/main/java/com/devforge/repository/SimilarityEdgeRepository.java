package com.devforge.repository;

import com.devforge.domain.SimilarityEdge;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface SimilarityEdgeRepository extends JpaRepository<SimilarityEdge, UUID> {
    List<SimilarityEdge> findByRunId(UUID runId);
}
