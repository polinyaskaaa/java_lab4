package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SimulatedAgencyTest {

    private final CreditRequest request = new CreditRequest("1234567890", new BigDecimal("10000"), 12);

    @Test
    @DisplayName("score is in [300, 850], name is set")
    void testScoreRange() throws InterruptedException {
        SimulatedAgency agency = new SimulatedAgency("Bureau", 0, 0, 0.0, 0.0);

        for (int i = 0; i < 1_000; i++) {
            RiskScore score = agency.fetchRiskScore(request);
            assertEquals("Bureau", score.agencyName());
            assertTrue(score.score() >= 300 && score.score() <= 850, "score " + score.score());
            assertFalse(score.isBlacklisted());
        }
    }

    @Test
    @DisplayName("call blocks for the configured delay")
    void testDelay() throws InterruptedException {
        SimulatedAgency agency = new SimulatedAgency("Bureau", 300, 700, 0.0, 0.0);

        long start = System.nanoTime();
        agency.fetchRiskScore(request);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertTrue(elapsedMs >= 300 && elapsedMs < 1_000, "took " + elapsedMs + " ms");
    }

    @Test
    @DisplayName("failure probability 1.0: AgencyUnavailableException")
    void testFailure() {
        SimulatedAgency agency = new SimulatedAgency("Bureau", 0, 0, 0.0, 1.0);

        Exception ex = assertThrows(AgencyUnavailableException.class, () -> agency.fetchRiskScore(request));
        assertEquals("Bureau: agency unavailable", ex.getMessage());
    }

    @Test
    @DisplayName("blacklist probability 1.0: always blacklisted")
    void testBlacklisted() throws InterruptedException {
        SimulatedAgency agency = new SimulatedAgency("BlacklistRegistry", 0, 0, 1.0, 0.0);

        assertTrue(agency.fetchRiskScore(request).isBlacklisted());
    }

    @Test
    @Timeout(2)
    @DisplayName("blocking call reacts to interruption")
    void testInterrupt() throws InterruptedException {
        SimulatedAgency agency = new SimulatedAgency("Bureau", 10_000, 10_000, 0.0, 0.0);
        AtomicReference<Throwable> error = new AtomicReference<>();

        Thread thread = Thread.ofVirtual().start(() -> {
            try {
                agency.fetchRiskScore(request);
            } catch (Throwable e) {
                error.set(e);
            }
        });
        thread.interrupt();
        thread.join();

        assertInstanceOf(InterruptedException.class, error.get());
    }

    @Test
    @DisplayName("default agencies of variant 2")
    void testDefaultAgencies() {
        List<String> names = SimulatedAgency.defaultAgencies().stream()
                .map(agency -> ((SimulatedAgency) agency).name())
                .toList();

        assertEquals(List.of("BureauCreditHistory", "BankInternalScoring", "BlacklistRegistry"), names);
    }

    @Test
    @DisplayName("invalid configuration")
    void testInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new SimulatedAgency(" ", 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedAgency("A", 500, 100, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedAgency("A", -1, 100, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedAgency("A", 0, 0, 1.5, 0));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedAgency("A", 0, 0, 0, -0.1));
    }
}
