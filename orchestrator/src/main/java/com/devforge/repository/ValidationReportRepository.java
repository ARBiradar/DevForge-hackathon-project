package com.devforge.repository;

import com.devforge.domain.ValidationReportEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ValidationReportRepository extends JpaRepository<ValidationReportEntity, UUID> {
    List<ValidationReportEntity> findByTaskIdOrderByCreatedAtDesc(UUID taskId);
    Optional<ValidationReportEntity> findTopByTaskIdOrderByCreatedAtDesc(UUID taskId);
}
