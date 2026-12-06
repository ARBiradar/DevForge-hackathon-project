package com.devforge.repository;

import com.devforge.domain.TestSuiteEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface TestSuiteRepository extends JpaRepository<TestSuiteEntity, UUID> {
    Optional<TestSuiteEntity> findByTaskId(UUID taskId);
}
