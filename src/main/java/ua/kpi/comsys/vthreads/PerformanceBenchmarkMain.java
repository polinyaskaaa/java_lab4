package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;

public final class PerformanceBenchmarkMain {

    static final int DEFAULT_REQUESTS = 10_000;
    static final int DEFAULT_WARMUP = 1_000;
    static final int DEFAULT_POOL_SIZE = 100;

    static final Duration BENCHMARK_AGENCY_TIMEOUT = Duration.ofHours(1);

    private static final long BYTES_IN_MB = 1024 * 1024;
    private static final long RUN_LIMIT_MINUTES = 120;
    private static final long REQUEST_SEED = 42;

    private PerformanceBenchmarkMain() {
    }

    public static void main(String[] args) throws Exception {
        Config config = Config.parse(args);
        List<CreditAgency> agencies = SimulatedAgency.defaultAgencies();
        printHeader(config);

        List<CreditRequest> warmup = generateRequests(config.warmup(), REQUEST_SEED);
        List<CreditRequest> load = generateRequests(config.requests(), REQUEST_SEED + 1);

        List<BenchmarkResult> results = new ArrayList<>();
        try (LoadDriver driver = new ThreadPoolDriver(agencies, config.poolSize(), BENCHMARK_AGENCY_TIMEOUT)) {
            results.add(runScenario(driver, warmup, load));
        }
        try (LoadDriver driver = new CompletableFutureDriver(agencies, config.poolSize(), BENCHMARK_AGENCY_TIMEOUT)) {
            results.add(runScenario(driver, warmup, load));
        }
        try (LoadDriver driver = new VirtualThreadDriver(agencies, BENCHMARK_AGENCY_TIMEOUT)) {
            results.add(runScenario(driver, warmup, load));
        }

        printReport(results);
    }

    static BenchmarkResult runScenario(LoadDriver driver, List<CreditRequest> warmup, List<CreditRequest> load)
            throws InterruptedException, TimeoutException {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();

        log(driver, "warm-up: " + warmup.size() + " requests");
        if (!warmup.isEmpty()) {
            runLoad(driver, warmup);
        }

        System.gc();
        int baselineThreads = threads.getThreadCount();
        threads.resetPeakThreadCount();
        log(driver, "execution: " + load.size() + " parallel requests");

        LoadResult result;
        long heapAtEnd;
        try (HeapSampler heap = HeapSampler.start()) {
            result = runLoad(driver, load);
            heapAtEnd = usedHeapBytes();
            heap.sample();
            int peakThreads = threads.getPeakThreadCount();
            double seconds = result.totalNanos() / 1_000_000_000.0;
            BenchmarkResult benchmark = new BenchmarkResult(
                    driver.name(),
                    load.size(),
                    TimeUnit.NANOSECONDS.toMillis(result.totalNanos()),
                    load.size() / seconds,
                    LatencyStats.fromNanos(result.latenciesNanos()),
                    baselineThreads,
                    peakThreads,
                    heap.maxBytes() / BYTES_IN_MB,
                    heapAtEnd / BYTES_IN_MB,
                    result.approved(),
                    result.rejected(),
                    result.errors());
            log(driver, String.format(Locale.ROOT, "done in %d ms", benchmark.totalMs()));
            return benchmark;
        }
    }

    static LoadResult runLoad(LoadDriver driver, List<CreditRequest> requests)
            throws InterruptedException, TimeoutException {
        int count = requests.size();
        long[] latencies = new long[count];
        AtomicInteger approved = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(count);

        long start = System.nanoTime();
        for (int i = 0; i < count; i++) {
            int index = i;
            long submittedAt = System.nanoTime();
            driver.submit(requests.get(i), (verdict, error) -> {
                latencies[index] = System.nanoTime() - submittedAt;
                if (error != null) {
                    errors.incrementAndGet();
                } else if (verdict.approved()) {
                    approved.incrementAndGet();
                } else {
                    rejected.incrementAndGet();
                }
                done.countDown();
            });
        }
        if (!done.await(RUN_LIMIT_MINUTES, TimeUnit.MINUTES)) {
            throw new TimeoutException(driver.name() + " did not finish in " + RUN_LIMIT_MINUTES + " minutes");
        }
        long total = System.nanoTime() - start;
        return new LoadResult(total, latencies, approved.get(), rejected.get(), errors.get());
    }

    static List<CreditRequest> generateRequests(int count, long seed) {
        Random random = new Random(seed);
        List<CreditRequest> requests = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String taxId = String.format(Locale.ROOT, "%010d", random.nextLong(10_000_000_000L));
            BigDecimal amount = BigDecimal.valueOf(random.nextLong(100_000L, 100_000_001L), 2);
            int term = random.nextInt(CreditRequestValidator.MIN_TERM_MONTHS, CreditRequestValidator.MAX_TERM_MONTHS + 1);
            requests.add(new CreditRequest(taxId, amount, term));
        }
        return requests;
    }

    static long usedHeapBytes() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static void printHeader(Config config) {
        Runtime runtime = Runtime.getRuntime();
        System.out.println("=== Financial scoring benchmark (variant 2) ===");
        System.out.printf(Locale.ROOT, "Java %s, CPUs: %d, max heap: %d MB%n",
                Runtime.version(), runtime.availableProcessors(), runtime.maxMemory() / BYTES_IN_MB);
        System.out.printf(Locale.ROOT, "Requests: %d (warm-up: %d), platform pool size: %d%n",
                config.requests(), config.warmup(), config.poolSize());
        System.out.printf(Locale.ROOT, "Agencies: 3 x blocking I/O %d-%d ms, failure probability %.0f%%%n%n",
                SimulatedAgency.MIN_DELAY_MS, SimulatedAgency.MAX_DELAY_MS,
                SimulatedAgency.DEFAULT_FAILURE_PROBABILITY * 100);
    }

    private static void printReport(List<BenchmarkResult> results) {
        String format = "%-18s %10s %12s %9s %9s %9s %14s %10s %9s %9s %9s %7s%n";
        System.out.println();
        System.out.println("=== Results ===");
        System.out.printf(Locale.ROOT, format, "Approach", "Total, ms", "Thr, ops/s", "p50, ms", "p95, ms",
                "p99, ms", "OS threads*", "Heap pk MB", "Heap MB", "Approved", "Rejected", "Errors");
        for (BenchmarkResult r : results) {
            System.out.printf(Locale.ROOT, format, r.approach(), r.totalMs(),
                    String.format(Locale.ROOT, "%.1f", r.throughput()),
                    String.format(Locale.ROOT, "%.1f", r.latency().p50Ms()),
                    String.format(Locale.ROOT, "%.1f", r.latency().p95Ms()),
                    String.format(Locale.ROOT, "%.1f", r.latency().p99Ms()),
                    r.baselineThreads() + " -> " + r.peakThreads(),
                    r.heapPeakMb(), r.heapAtEndMb(), r.approved(), r.rejected(), r.errors());
        }
        System.out.println("* live platform threads before the execution phase -> peak during it "
                + "(ThreadMXBean.getPeakThreadCount)");
        System.out.println("Heap pk MB - peak of (totalMemory - freeMemory) sampled every 10 ms; "
                + "Heap MB - the same value right after the run");

        BenchmarkResult classic = results.getFirst();
        BenchmarkResult virtual = results.getLast();
        System.out.printf(Locale.ROOT, "%n%s vs %s: throughput x%.1f, p99 latency x%.1f lower%n",
                virtual.approach(), classic.approach(),
                virtual.throughput() / classic.throughput(),
                classic.latency().p99Ms() / virtual.latency().p99Ms());
    }

    private static void log(LoadDriver driver, String message) {
        System.out.printf("[%s] %s%n", driver.name(), message);
    }

    record Config(int requests, int warmup, int poolSize) {

        static Config parse(String[] args) {
            int requests = DEFAULT_REQUESTS;
            int warmup = DEFAULT_WARMUP;
            int poolSize = DEFAULT_POOL_SIZE;
            for (String arg : args) {
                String[] parts = arg.split("=", 2);
                if (parts.length != 2) {
                    throw new IllegalArgumentException("Expected --name=value, got: " + arg);
                }
                int value = Integer.parseInt(parts[1]);
                switch (parts[0]) {
                    case "--requests" -> requests = value;
                    case "--warmup" -> warmup = value;
                    case "--pool-size" -> poolSize = value;
                    default -> throw new IllegalArgumentException("Unknown option: " + parts[0]);
                }
            }
            if (requests <= 0 || warmup < 0 || poolSize <= 0) {
                throw new IllegalArgumentException("requests and pool-size must be > 0, warmup >= 0");
            }
            return new Config(requests, warmup, poolSize);
        }
    }

    record LoadResult(long totalNanos, long[] latenciesNanos, int approved, int rejected, int errors) {
    }

    record BenchmarkResult(String approach, int requests, long totalMs, double throughput, LatencyStats latency,
                           int baselineThreads, int peakThreads, long heapPeakMb, long heapAtEndMb,
                           int approved, int rejected, int errors) {
    }

    interface LoadDriver extends AutoCloseable {

        String name();

        void submit(CreditRequest request, BiConsumer<ScoringVerdict, Throwable> callback);

        @Override
        void close();
    }

    static final class ThreadPoolDriver implements LoadDriver {

        private final ThreadPoolScoringEngine engine;
        private final ExecutorService requestPool;

        ThreadPoolDriver(List<CreditAgency> agencies, int poolSize, Duration timeout) {
            this.engine = new ThreadPoolScoringEngine(agencies, poolSize, timeout);
            this.requestPool = new ThreadPoolExecutor(poolSize, poolSize, 0L, TimeUnit.MILLISECONDS,
                    new LinkedBlockingQueue<>(), Thread.ofPlatform().name("tp-request-", 0).factory());
        }

        @Override
        public String name() {
            return "ThreadPoolExecutor";
        }

        @Override
        public void submit(CreditRequest request, BiConsumer<ScoringVerdict, Throwable> callback) {
            requestPool.execute(() -> complete(() -> engine.evaluateRequest(request), callback));
        }

        @Override
        public void close() {
            requestPool.close();
            engine.close();
        }
    }

    static final class CompletableFutureDriver implements LoadDriver {

        private final CompletableFutureScoringEngine engine;

        CompletableFutureDriver(List<CreditAgency> agencies, int poolSize, Duration timeout) {
            this.engine = new CompletableFutureScoringEngine(agencies, poolSize, timeout);
        }

        @Override
        public String name() {
            return "CompletableFuture";
        }

        @Override
        public void submit(CreditRequest request, BiConsumer<ScoringVerdict, Throwable> callback) {
            try {
                engine.evaluateRequestAsync(request).whenComplete(callback);
            } catch (RuntimeException e) {
                callback.accept(null, e);
            }
        }

        @Override
        public void close() {
            engine.close();
        }
    }

    static final class VirtualThreadDriver implements LoadDriver {

        private final VirtualThreadScoringEngine engine;
        private final ExecutorService requestExecutor = Executors.newVirtualThreadPerTaskExecutor();

        VirtualThreadDriver(List<CreditAgency> agencies, Duration timeout) {
            this.engine = new VirtualThreadScoringEngine(agencies, timeout);
        }

        @Override
        public String name() {
            return "VirtualThreads";
        }

        @Override
        public void submit(CreditRequest request, BiConsumer<ScoringVerdict, Throwable> callback) {
            requestExecutor.execute(() -> complete(() -> engine.evaluateRequest(request), callback));
        }

        @Override
        public void close() {
            requestExecutor.close();
        }
    }

    private interface VerdictCall {
        ScoringVerdict call();
    }

    private static void complete(VerdictCall call, BiConsumer<ScoringVerdict, Throwable> callback) {
        ScoringVerdict verdict;
        try {
            verdict = call.call();
        } catch (RuntimeException e) {
            callback.accept(null, e);
            return;
        }
        callback.accept(verdict, null);
    }

    static final class HeapSampler implements AutoCloseable {

        private static final long PERIOD_MS = 10;

        private final AtomicLong maxBytes = new AtomicLong();
        private final Thread thread;

        private HeapSampler() {
            this.thread = Thread.ofPlatform().daemon().name("heap-sampler").unstarted(this::loop);
        }

        static HeapSampler start() {
            HeapSampler sampler = new HeapSampler();
            sampler.sample();
            sampler.thread.start();
            return sampler;
        }

        void sample() {
            maxBytes.accumulateAndGet(usedHeapBytes(), Math::max);
        }

        long maxBytes() {
            return maxBytes.get();
        }

        private void loop() {
            try {
                while (!Thread.currentThread().isInterrupted()) {
                    sample();
                    Thread.sleep(PERIOD_MS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public void close() throws InterruptedException {
            thread.interrupt();
            thread.join();
        }
    }
}
