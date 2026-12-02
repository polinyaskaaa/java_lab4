package ua.kpi.comsys.vthreads;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class CompletableFutureScoringEngine implements FinancialScoringEngine, AutoCloseable {

    public static final int DEFAULT_POOL_SIZE = 10;

    private final List<CreditAgency> agencies;
    private final Duration agencyTimeout;
    private final ThreadPoolExecutor executor;

    public CompletableFutureScoringEngine() {
        this(SimulatedAgency.defaultAgencies(), DEFAULT_POOL_SIZE, AgencyCalls.DEFAULT_TIMEOUT);
    }

    public CompletableFutureScoringEngine(List<CreditAgency> agencies, int poolSize, Duration agencyTimeout) {
        AgencyCalls.checkPoolSize(poolSize);
        this.agencies = AgencyCalls.checkAgencies(agencies);
        this.agencyTimeout = AgencyCalls.checkTimeout(agencyTimeout);
        this.executor = new ThreadPoolExecutor(
                poolSize, poolSize,
                0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                Thread.ofPlatform().name("cf-agency-", 0).factory());
    }

    @Override
    public ScoringVerdict evaluateRequest(CreditRequest request) {
        try {
            return evaluateRequestAsync(request).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
    }

    public CompletableFuture<ScoringVerdict> evaluateRequestAsync(CreditRequest request) {
        CreditRequestValidator.validate(request);
        long start = System.nanoTime();

        List<CompletableFuture<Optional<RiskScore>>> calls = agencies.stream()
                .map(agency -> CompletableFuture
                        .supplyAsync(() -> callAgency(agency, request), executor)
                        .orTimeout(agencyTimeout.toNanos(), TimeUnit.NANOSECONDS)
                        .handle((score, error) -> error == null ? Optional.of(score) : Optional.<RiskScore>empty()))
                .toList();

        return CompletableFuture.allOf(calls.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> calls.stream()
                        .map(CompletableFuture::join)
                        .flatMap(Optional::stream)
                        .toList())
                .thenApply(scores -> ScoringPolicy.buildVerdict(request, scores, agencies.size(), start));
    }

    @Override
    public void close() {
        executor.close();
    }

    private static RiskScore callAgency(CreditAgency agency, CreditRequest request) {
        try {
            return agency.fetchRiskScore(request);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CompletionException(e);
        }
    }
}
