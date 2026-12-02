package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScoringPolicyTest {

    private final CreditRequest request = new CreditRequest("1234567890", new BigDecimal("10000"), 12);

    private ScoringVerdict verdict(RiskScore... scores) {
        return ScoringPolicy.buildVerdict(request, List.of(scores), 3, System.nanoTime());
    }

    private static RiskScore score(int value) {
        return new RiskScore("agency", value, false);
    }

    @Test
    @DisplayName("finalScore is the integer average")
    void testAverage() {
        ScoringVerdict verdict = verdict(score(700), score(701), score(701));

        assertEquals(700, verdict.finalScore());
        assertTrue(verdict.approved());
    }

    @Test
    @DisplayName("exactly 650 is approved, 649 is rejected")
    void testThreshold() {
        assertTrue(verdict(score(650), score(650), score(650)).approved());

        ScoringVerdict rejected = verdict(score(650), score(650), score(649));
        assertEquals(649, rejected.finalScore());
        assertFalse(rejected.approved());
    }

    @Test
    @DisplayName("blacklisted: score 0 and rejected even with max scores")
    void testBlacklisted() {
        ScoringVerdict verdict = verdict(score(850), new RiskScore("BlacklistRegistry", 850, true), score(850));

        assertEquals(0, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @Test
    @DisplayName("missing agency answer: score 0 and rejected")
    void testMissingAnswer() {
        ScoringVerdict verdict = verdict(score(850), score(850));

        assertEquals(0, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @Test
    @DisplayName("no answers at all: score 0 and rejected")
    void testNoAnswers() {
        ScoringVerdict verdict = verdict();

        assertEquals(0, verdict.finalScore());
        assertFalse(verdict.approved());
    }

    @Test
    @DisplayName("verdict keeps request, traceId prefix and time")
    void testVerdictFields() {
        ScoringVerdict verdict = verdict(score(700), score(700), score(700));

        assertSame(request, verdict.request());
        assertTrue(verdict.traceId().startsWith("TRACE-FIN-"));
        assertTrue(verdict.processingTimeMs() >= 0);
    }
}
