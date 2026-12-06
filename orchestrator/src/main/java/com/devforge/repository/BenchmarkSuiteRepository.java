package com.devforge.repository;

import com.devforge.domain.BenchmarkSuite;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface BenchmarkSuiteRepository extends JpaRepository<BenchmarkSuite, UUID> {
    List<BenchmarkSuite> findAllByOrderByCreatedAtDesc();
    List<BenchmarkSuite> findByOwnerUsernameOrderByCreatedAtDesc(String ownerUsername);
}
