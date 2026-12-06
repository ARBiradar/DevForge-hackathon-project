package com.devforge.repository;

import com.devforge.domain.ChallengePackageEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface ChallengePackageRepository extends JpaRepository<ChallengePackageEntity, UUID> {
    Optional<ChallengePackageEntity> findByTaskId(UUID taskId);
}
