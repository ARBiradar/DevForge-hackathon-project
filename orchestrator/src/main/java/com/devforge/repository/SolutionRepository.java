package com.devforge.repository;

import com.devforge.domain.SolutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface SolutionRepository extends JpaRepository<SolutionEntity, UUID> {
    Optional<SolutionEntity> findByTaskId(UUID taskId);
}
