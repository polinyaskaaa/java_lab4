package ua.kpi.comsys.vthreads;

import java.util.Arrays;

public record LatencyStats(double p50Ms, double p95Ms, double p99Ms, double maxMs) {

    private static final double NANOS_PER_MS = 1_000_000.0;

    public static LatencyStats fromNanos(long[] latenciesNanos) {
        if (latenciesNanos == null || latenciesNanos.length == 0) {
            throw new IllegalArgumentException("latencies cannot be empty");
        }
        long[] sorted = latenciesNanos.clone();
        Arrays.sort(sorted);
        return new LatencyStats(
                percentile(sorted, 50) / NANOS_PER_MS,
                percentile(sorted, 95) / NANOS_PER_MS,
                percentile(sorted, 99) / NANOS_PER_MS,
                sorted[sorted.length - 1] / NANOS_PER_MS);
    }

    static long percentile(long[] sorted, double percent) {
        int rank = (int) Math.ceil(percent / 100.0 * sorted.length);
        return sorted[Math.max(0, rank - 1)];
    }
}
