package ua.kpi.comsys.vthreads;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class VirtualThreadScoringEngine implements FinancialScoringEngine {

    private final List<CreditAgency> agencies;
    private final Duration agencyTimeout;

    public VirtualThreadScoringEngine() {
        this(SimulatedAgency.defaultAgencies(), AgencyCalls.DEFAULT_TIMEOUT);
    }

    public VirtualThreadScoringEngine(List<CreditAgency> agencies, Duration agencyTimeout) {
        this.agencies = AgencyCalls.checkAgencies(agencies);
        this.agencyTimeout = AgencyCalls.checkTimeout(agencyTimeout);
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {
        CreditRequestValidator.validate(request);
        long start = System.nanoTime();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<RiskScore>> futures = executor.invokeAll(
                    AgencyCalls.tasks(agencies, request), agencyTimeout.toNanos(), TimeUnit.NANOSECONDS);
            return ScoringPolicy.buildVerdict(request, AgencyCalls.successful(futures), agencies.size(), start);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Scoring was interrupted", e);
        }
    }
}
