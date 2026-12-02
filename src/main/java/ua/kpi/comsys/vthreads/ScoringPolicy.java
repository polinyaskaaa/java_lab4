package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class ScoringPolicy {

    static final int APPROVAL_THRESHOLD = 650;
    static final String TRACE_PREFIX = "TRACE-FIN-";

    private ScoringPolicy() {
    }

    static ScoringVerdict buildVerdict(CreditRequest request, List<RiskScore> scores,
                                       int expectedResponses, long startNanos) {
        boolean complete = !scores.isEmpty() && scores.size() == expectedResponses;
        boolean blacklisted = scores.stream().anyMatch(RiskScore::isBlacklisted);

        int finalScore = 0;
        boolean approved = false;
        if (complete && !blacklisted) {
            finalScore = scores.stream().mapToInt(RiskScore::score).sum() / scores.size();
            approved = finalScore >= APPROVAL_THRESHOLD;
        }

        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        return new ScoringVerdict(TRACE_PREFIX + UUID.randomUUID(), request, finalScore, approved, elapsedMs);
    }
}
