package com.devforge.repository;

import com.devforge.domain.LlmCallLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface LlmCallLogRepository extends JpaRepository<LlmCallLog, UUID> {
    List<LlmCallLog> findByRunIdOrderByCreatedAtAsc(UUID runId);
}
