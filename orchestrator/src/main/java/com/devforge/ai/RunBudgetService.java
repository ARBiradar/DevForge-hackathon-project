package com.devforge.ai;

import com.devforge.domain.PipelineRun;
import com.devforge.repository.PipelineRunRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class RunBudgetService {
    public static class BudgetExceededException extends RuntimeException {
        public BudgetExceededException(String message) {
            super(message);
        }
    }

    private final PipelineRunRepository runRepository;

    public RunBudgetService(PipelineRunRepository runRepository) {
        this.runRepository = runRepository;
    }

    @Transactional
    public synchronized void checkAndReserve(UUID runId, BigDecimal estimatedCostUsd) {
        PipelineRun run = runRepository.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException("Run not found: " + runId));
        BigDecimal next = run.getTotalCostUsd().add(estimatedCostUsd);
        if (next.compareTo(run.getBudgetCapUsd()) > 0) {
            throw new BudgetExceededException("Run budget cap of $" + run.getBudgetCapUsd() + " reached (current: $" + run.getTotalCostUsd() + ")");
        }
    }

    @Transactional
    public synchronized void recordSpend(UUID runId, BigDecimal actualCostUsd) {
        int updated = runRepository.addSpendAtomically(runId, actualCostUsd);
        if (updated == 0) {
            throw new IllegalArgumentException("Run not found: " + runId);
        }
    }
}
