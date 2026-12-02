package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ThreadPoolScoringEngineTest extends FinancialScoringEngineContractTest {

    @Override
    protected FinancialScoringEngine createEngine(List<CreditAgency> agencies, Duration timeout) {
        return new ThreadPoolScoringEngine(agencies, 4, timeout);
    }

    @Test
    @Timeout(5)
    @DisplayName("timed out agency call is interrupted, the pool thread is freed")
    void testTimedOutCallIsInterrupted() throws InterruptedException {
        CountDownLatch interrupted = new CountDownLatch(1);
        CreditAgency hanging = request -> {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                interrupted.countDown();
                throw e;
            }
            return new RiskScore("hanging", 700, false);
        };
        FinancialScoringEngine engine = engine(
                List.of(hanging, fixed("B", 700, false), fixed("C", 700, false)), Duration.ofMillis(100));

        engine.evaluateRequest(validRequest());

        assertTrue(interrupted.await(1, TimeUnit.SECONDS));
    }

    @Test
    @DisplayName("pool size must be positive")
    void testInvalidPoolSize() {
        assertThrows(IllegalArgumentException.class,
                () -> new ThreadPoolScoringEngine(List.of(fixed("A", 700, false)), 0, Duration.ofSeconds(1)));
    }

    @Test
    @DisplayName("closed engine does not accept requests")
    void testClosed() {
        ThreadPoolScoringEngine engine = new ThreadPoolScoringEngine(
                List.of(fixed("A", 700, false)), 2, Duration.ofSeconds(1));
        engine.close();

        assertThrows(RejectedExecutionException.class, () -> engine.evaluateRequest(validRequest()));
    }
}
