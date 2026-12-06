package com.devforge.api;

import com.devforge.api.dto.ApiDtos.BenchmarkSuiteDto;
import com.devforge.domain.BenchmarkSuite;
import com.devforge.pipeline.BenchmarkService;
import com.devforge.pipeline.PipelineOrchestratorService;
import com.devforge.repository.BenchmarkSuiteRepository;
import com.devforge.security.OwnershipAuthorizationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/benchmarks")
public class BenchmarkController {
    public record BenchmarkRequest(
            String name,
            @NotEmpty List<UUID> repositoryIds,
            @Min(1) @Max(10) Integer repeatCount,
            @Min(1) @Max(20) Integer taskCount,
            @DecimalMin("0.01") @DecimalMax("500.00") BigDecimal budgetCapUsd
    ) {}

    private final BenchmarkSuiteRepository benchmarkRepository;
    private final BenchmarkService benchmarkService;
    private final OwnershipAuthorizationService authz;

    public BenchmarkController(
            BenchmarkSuiteRepository benchmarkRepository,
            BenchmarkService benchmarkService,
            OwnershipAuthorizationService authz
    ) {
        this.benchmarkRepository = benchmarkRepository;
        this.benchmarkService = benchmarkService;
        this.authz = authz;
    }

    @GetMapping
    public List<BenchmarkSuiteDto> list(Authentication auth) {
        List<BenchmarkSuite> suites = authz.isAdmin(auth)
                ? benchmarkRepository.findAllByOrderByCreatedAtDesc()
                : benchmarkRepository.findByOwnerUsernameOrderByCreatedAtDesc(authz.currentUsername(auth));
        return suites.stream().map(BenchmarkSuiteDto::from).toList();
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public BenchmarkSuiteDto run(@Valid @RequestBody BenchmarkRequest req, Authentication auth) {
        PipelineOrchestratorService.RunConfig cfg = new PipelineOrchestratorService.RunConfig(
                req.taskCount() != null ? req.taskCount() : 4,
                List.of("FEATURE", "BUG_FIX", "CODE_IMPROVEMENT"),
                req.budgetCapUsd() != null ? req.budgetCapUsd() : new BigDecimal("5.00"),
                3, 70.0, 0.80, false
        );
        return BenchmarkSuiteDto.from(benchmarkService.runBenchmark(
                req.name(),
                req.repositoryIds(),
                req.repeatCount() != null ? req.repeatCount() : 1,
                cfg,
                auth.getName()
        ));
    }
}
