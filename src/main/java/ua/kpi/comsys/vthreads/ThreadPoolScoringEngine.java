package ua.kpi.comsys.vthreads;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class ThreadPoolScoringEngine implements FinancialScoringEngine, AutoCloseable {

    public static final int DEFAULT_POOL_SIZE = 10;

    private final List<CreditAgency> agencies;
    private final Duration agencyTimeout;
    private final ThreadPoolExecutor executor;

    public ThreadPoolScoringEngine() {
        this(SimulatedAgency.defaultAgencies(), DEFAULT_POOL_SIZE, AgencyCalls.DEFAULT_TIMEOUT);
    }

    public ThreadPoolScoringEngine(List<CreditAgency> agencies, int poolSize, Duration agencyTimeout) {
        AgencyCalls.checkPoolSize(poolSize);
        this.agencies = AgencyCalls.checkAgencies(agencies);
        this.agencyTimeout = AgencyCalls.checkTimeout(agencyTimeout);
        this.executor = new ThreadPoolExecutor(
                poolSize, poolSize,
                0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                Thread.ofPlatform().name("tp-agency-", 0).factory());
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {
        CreditRequestValidator.validate(request);
        long start = System.nanoTime();
        try {
            List<Future<RiskScore>> futures = executor.invokeAll(
                    AgencyCalls.tasks(agencies, request), agencyTimeout.toNanos(), TimeUnit.NANOSECONDS);
            return ScoringPolicy.buildVerdict(request, AgencyCalls.successful(futures), agencies.size(), start);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Scoring was interrupted", e);
        }
    }

    @Override
    public void close() {
        executor.close();
    }
}
