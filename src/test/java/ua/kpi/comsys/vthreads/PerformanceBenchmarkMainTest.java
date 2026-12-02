package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PerformanceBenchmarkMainTest {

    private static final List<CreditAgency> FAST_AGENCIES = List.of(
            new SimulatedAgency("A", 5, 10, 0.0, 0.0),
            new SimulatedAgency("B", 5, 10, 0.0, 0.0),
            new SimulatedAgency("C", 5, 10, 0.0, 0.0));

    @Test
    @DisplayName("percentiles use the nearest-rank method")
    void testPercentiles() {
        long[] nanos = new long[100];
        for (int i = 0; i < 100; i++) {
            nanos[99 - i] = (i + 1) * 1_000_000L;
        }

        LatencyStats stats = LatencyStats.fromNanos(nanos);

        assertEquals(50.0, stats.p50Ms());
        assertEquals(95.0, stats.p95Ms());
        assertEquals(99.0, stats.p99Ms());
        assertEquals(100.0, stats.maxMs());
    }

    @Test
    @DisplayName("percentiles of a single value")
    void testSingleLatency() {
        LatencyStats stats = LatencyStats.fromNanos(new long[]{2_000_000L});

        assertEquals(2.0, stats.p50Ms());
        assertEquals(2.0, stats.p99Ms());
        assertThrows(IllegalArgumentException.class, () -> LatencyStats.fromNanos(new long[0]));
    }

    @Test
    @DisplayName("generated requests are valid and reproducible")
    void testGeneratedRequests() {
        List<CreditRequest> requests = PerformanceBenchmarkMain.generateRequests(1_000, 7);

        assertEquals(1_000, requests.size());
        requests.forEach(request -> assertDoesNotThrow(() -> CreditRequestValidator.validate(request)));
        assertEquals(requests, PerformanceBenchmarkMain.generateRequests(1_000, 7));
    }

    @Test
    @DisplayName("command line options")
    void testConfig() {
        var config = PerformanceBenchmarkMain.Config.parse(new String[]{"--requests=500", "--pool-size=10"});

        assertEquals(500, config.requests());
        assertEquals(PerformanceBenchmarkMain.DEFAULT_WARMUP, config.warmup());
        assertEquals(10, config.poolSize());
        assertThrows(IllegalArgumentException.class,
                () -> PerformanceBenchmarkMain.Config.parse(new String[]{"--unknown=1"}));
        assertThrows(IllegalArgumentException.class,
                () -> PerformanceBenchmarkMain.Config.parse(new String[]{"--requests=0"}));
    }

    @Test
    @Timeout(30)
    @DisplayName("every approach processes the whole load and closes cleanly")
    void testScenarios() throws Exception {
        List<CreditRequest> warmup = PerformanceBenchmarkMain.generateRequests(50, 1);
        List<CreditRequest> load = PerformanceBenchmarkMain.generateRequests(300, 2);
        Duration timeout = Duration.ofSeconds(10);

        List<PerformanceBenchmarkMain.LoadDriver> drivers = List.of(
                new PerformanceBenchmarkMain.ThreadPoolDriver(FAST_AGENCIES, 8, timeout),
                new PerformanceBenchmarkMain.CompletableFutureDriver(FAST_AGENCIES, 8, timeout),
                new PerformanceBenchmarkMain.VirtualThreadDriver(FAST_AGENCIES, timeout));

        for (PerformanceBenchmarkMain.LoadDriver driver : drivers) {
            try (driver) {
                var result = PerformanceBenchmarkMain.runScenario(driver, warmup, load);

                assertEquals(300, result.requests());
                assertEquals(300, result.approved() + result.rejected());
                assertEquals(0, result.errors());
                assertTrue(result.throughput() > 0);
                assertTrue(result.peakThreads() >= result.baselineThreads());
                assertTrue(result.heapPeakMb() >= 0);
            }
        }
    }
}
