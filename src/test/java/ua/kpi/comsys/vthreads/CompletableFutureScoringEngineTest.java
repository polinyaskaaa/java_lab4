package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class CompletableFutureScoringEngineTest extends FinancialScoringEngineContractTest {

    @Override
    protected FinancialScoringEngine createEngine(List<CreditAgency> agencies, Duration timeout) {
        return new CompletableFutureScoringEngine(agencies, 4, timeout);
    }

    @Test
    @Timeout(5)
    @DisplayName("evaluateRequestAsync does not block the caller")
    void testAsyncDoesNotBlock() {
        CompletableFutureScoringEngine engine = (CompletableFutureScoringEngine) engine(
                slow("A", 700, 300), slow("B", 700, 300), slow("C", 700, 300));

        long start = System.nanoTime();
        CompletableFuture<ScoringVerdict> future = engine.evaluateRequestAsync(validRequest());
        long submitMs = (System.nanoTime() - start) / 1_000_000;

        assertTrue(submitMs < 200, "submit took " + submitMs + " ms");
        assertFalse(future.isDone());
        assertTrue(future.join().approved());
    }

    @Test
    @DisplayName("evaluateRequestAsync validates synchronously")
    void testAsyncValidation() {
        CompletableFutureScoringEngine engine = (CompletableFutureScoringEngine) engine(fixed("A", 700, false));

        assertThrows(IllegalArgumentException.class, () -> engine.evaluateRequestAsync(null));
    }
}
