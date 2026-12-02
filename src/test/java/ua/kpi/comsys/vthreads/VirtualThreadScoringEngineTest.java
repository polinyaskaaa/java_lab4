package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class VirtualThreadScoringEngineTest extends FinancialScoringEngineContractTest {

    @Override
    protected FinancialScoringEngine createEngine(List<CreditAgency> agencies, Duration timeout) {
        return new VirtualThreadScoringEngine(agencies, timeout);
    }

    @Test
    @Timeout(5)
    @DisplayName("timed out agency call is interrupted before evaluateRequest returns")
    void testTimedOutCallIsInterrupted() {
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

        assertEquals(0, interrupted.getCount());
    }

    @Test
    @Timeout(15)
    @DisplayName("10 000 simultaneous requests do not create 10 000 OS threads")
    void testTenThousandConcurrentRequests() throws Exception {
        FinancialScoringEngine engine = engine(slow("A", 700, 200), slow("B", 700, 200), slow("C", 700, 200));
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        threads.resetPeakThreadCount();

        List<Future<ScoringVerdict>> results = new ArrayList<>();
        long start = System.nanoTime();
        try (ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 10_000; i++) {
                results.add(clients.submit(() -> engine.evaluateRequest(validRequest())));
            }
        }
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        for (Future<ScoringVerdict> result : results) {
            assertTrue(result.get().approved());
        }
        assertTrue(elapsedMs < 10_000, "took " + elapsedMs + " ms");
        assertTrue(threads.getPeakThreadCount() < 1_000, "peak " + threads.getPeakThreadCount());
    }
}
