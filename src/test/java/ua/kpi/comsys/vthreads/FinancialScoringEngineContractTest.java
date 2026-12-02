package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

abstract class FinancialScoringEngineContractTest {

    private final List<AutoCloseable> resources = new ArrayList<>();

    protected abstract FinancialScoringEngine createEngine(List<CreditAgency> agencies, Duration timeout);

    protected FinancialScoringEngine engine(List<CreditAgency> agencies, Duration timeout) {
        FinancialScoringEngine engine = createEngine(agencies, timeout);
        if (engine instanceof AutoCloseable closeable) {
            resources.add(closeable);
        }
        return engine;
    }

    protected FinancialScoringEngine engine(CreditAgency... agencies) {
        return engine(List.of(agencies), Duration.ofSeconds(5));
    }

    @AfterEach
    void closeEngines() throws Exception {
        for (AutoCloseable resource : resources) {
            resource.close();
        }
    }

    static CreditRequest validRequest() {
        return new CreditRequest("1234567890", new BigDecimal("50000.00"), 24);
    }

    static CreditAgency fixed(String name, int score, boolean blacklisted) {
        return request -> new RiskScore(name, score, blacklisted);
    }

    static CreditAgency slow(String name, int score, long delayMs) {
        return request -> {
            Thread.sleep(delayMs);
            return new RiskScore(name, score, false);
        };
    }

    static CreditAgency failing(String name) {
        return request -> {
            throw new AgencyUnavailableException(name);
        };
    }

    @Test
    @DisplayName("good scores: average >= 650 is approved")
    void testApproved() {
        CreditRequest request = validRequest();
        ScoringVerdict verdict = engine(fixed("A", 700, false), fixed("B", 650, false), fixed("C", 801, false))
                .evaluateRequest(request);

        assertEquals(717, verdict.finalScore());
        assertTrue(verdict.approved());
        assertSame(request, verdict.request());
        assertTrue(verdict.processingTimeMs() >= 0);
    }

    @Test
    @DisplayName("traceId has format TRACE-FIN-<UUID> and is unique")
    void testTraceId() {
        FinancialScoringEngine engine = engine(fixed("A", 700, false), fixed("B", 700, false), fixed("C", 700, false));

        String first = engine.evaluateRequest(validRequest()).traceId();
        String second = engine.evaluateRequest(validRequest()).traceId();

        assertTrue(first.startsWith("TRACE-FIN-"));
        assertDoesNotThrow(() -> UUID.fromString(first.substring("TRACE-FIN-".length())));
        assertNotEquals(first, second);
    }

    @Test
    @DisplayName("average below 650 is rejected, the score is kept")
    void testRejectedByScore() {
        ScoringVerdict verdict = engine(fixed("A", 649, false), fixed("B", 650, false), fixed("C", 650, false))
                .evaluateRequest(validRequest());

        assertEquals(649, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @Test
    @DisplayName("one blacklisted answer: rejected and finalScore = 0")
    void testBlacklisted() {
        ScoringVerdict verdict = engine(fixed("A", 850, false), fixed("B", 850, false), fixed("C", 850, true))
                .evaluateRequest(validRequest());

        assertEquals(0, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @Test
    @DisplayName("I/O failure of an agency: no exception, request rejected")
    void testAgencyFailure() {
        ScoringVerdict verdict = engine(fixed("A", 850, false), failing("B"), fixed("C", 850, false))
                .evaluateRequest(validRequest());

        assertEquals(0, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @Test
    @Timeout(5)
    @DisplayName("hanging agency: timeout, request rejected, no hang")
    void testAgencyTimeout() {
        FinancialScoringEngine engine = engine(
                List.of(fixed("A", 850, false), slow("B", 850, 3_000), fixed("C", 850, false)),
                Duration.ofMillis(200));

        long start = System.nanoTime();
        ScoringVerdict verdict = engine.evaluateRequest(validRequest());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertFalse(verdict.approved());
        assertEquals(0, verdict.finalScore());
        assertTrue(elapsedMs < 2_000, "took " + elapsedMs + " ms");
    }

    @Test
    @Timeout(5)
    @DisplayName("agencies are called in parallel: 3 x 400 ms takes ~400 ms, not 1200 ms")
    void testParallelCalls() {
        FinancialScoringEngine engine = engine(slow("A", 700, 400), slow("B", 700, 400), slow("C", 700, 400));

        ScoringVerdict verdict = engine.evaluateRequest(validRequest());

        assertTrue(verdict.approved());
        assertTrue(verdict.processingTimeMs() >= 400);
        assertTrue(verdict.processingTimeMs() < 1_000, "took " + verdict.processingTimeMs() + " ms");
    }

    @Test
    @DisplayName("invalid request: IllegalArgumentException, agencies are not called")
    void testInvalidRequest() {
        AtomicInteger calls = new AtomicInteger();
        CreditAgency counting = request -> {
            calls.incrementAndGet();
            return new RiskScore("A", 700, false);
        };
        FinancialScoringEngine engine = engine(counting, counting, counting);

        assertThrows(IllegalArgumentException.class, () -> engine.evaluateRequest(null));
        assertThrows(IllegalArgumentException.class,
                () -> engine.evaluateRequest(new CreditRequest("12345", new BigDecimal("5000"), 12)));
        assertThrows(IllegalArgumentException.class,
                () -> engine.evaluateRequest(new CreditRequest("1234567890", new BigDecimal("999.99"), 12)));
        assertThrows(IllegalArgumentException.class,
                () -> engine.evaluateRequest(new CreditRequest("1234567890", new BigDecimal("5000"), 121)));
        assertEquals(0, calls.get());
    }

    @Test
    @DisplayName("works with the default simulated agencies")
    void testDefaultAgencies() {
        ScoringVerdict verdict = engine(SimulatedAgency.defaultAgencies(), Duration.ofSeconds(5))
                .evaluateRequest(validRequest());

        assertTrue(verdict.finalScore() == 0 || verdict.finalScore() >= SimulatedAgency.MIN_SCORE);
        assertTrue(verdict.finalScore() <= SimulatedAgency.MAX_SCORE);
        assertEquals(verdict.finalScore() >= 650, verdict.approved());
        assertTrue(verdict.processingTimeMs() >= SimulatedAgency.MIN_DELAY_MS);
    }

    @Test
    @DisplayName("invalid engine configuration: IllegalArgumentException")
    void testInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> createEngine(List.of(), Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class, () -> createEngine(null, Duration.ofSeconds(1)));
        assertThrows(IllegalArgumentException.class,
                () -> createEngine(List.of(fixed("A", 700, false)), Duration.ZERO));
    }
}
