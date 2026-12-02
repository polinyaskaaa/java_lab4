package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class SimulatedAgency implements CreditAgency {

    public static final int MIN_SCORE = 300;
    public static final int MAX_SCORE = 850;
    public static final int MIN_DELAY_MS = 300;
    public static final int MAX_DELAY_MS = 700;
    public static final double DEFAULT_FAILURE_PROBABILITY = 0.02;

    private final String name;
    private final int minDelayMs;
    private final int maxDelayMs;
    private final double blacklistProbability;
    private final double failureProbability;

    public SimulatedAgency(String name, int minDelayMs, int maxDelayMs,
                           double blacklistProbability, double failureProbability) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name cannot be blank");
        }
        if (minDelayMs < 0 || maxDelayMs < minDelayMs) {
            throw new IllegalArgumentException("delay range is invalid");
        }
        checkProbability(blacklistProbability, "blacklistProbability");
        checkProbability(failureProbability, "failureProbability");
        this.name = name;
        this.minDelayMs = minDelayMs;
        this.maxDelayMs = maxDelayMs;
        this.blacklistProbability = blacklistProbability;
        this.failureProbability = failureProbability;
    }

    public static List<CreditAgency> defaultAgencies() {
        return List.of(
                new SimulatedAgency("BureauCreditHistory", MIN_DELAY_MS, MAX_DELAY_MS,
                        0.01, DEFAULT_FAILURE_PROBABILITY),
                new SimulatedAgency("BankInternalScoring", MIN_DELAY_MS, MAX_DELAY_MS,
                        0.01, DEFAULT_FAILURE_PROBABILITY),
                new SimulatedAgency("BlacklistRegistry", MIN_DELAY_MS, MAX_DELAY_MS,
                        0.05, DEFAULT_FAILURE_PROBABILITY));
    }

    public String name() {
        return name;
    }

    @Override
    public RiskScore fetchRiskScore(CreditRequest request) throws InterruptedException {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Thread.sleep(random.nextLong(minDelayMs, maxDelayMs + 1L));

        if (random.nextDouble() < failureProbability) {
            throw new AgencyUnavailableException(name);
        }
        int score = random.nextInt(MIN_SCORE, MAX_SCORE + 1);
        boolean blacklisted = random.nextDouble() < blacklistProbability;
        return new RiskScore(name, score, blacklisted);
    }

    private static void checkProbability(double value, String field) {
        if (value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException(field + " must be in range [0, 1]");
        }
    }
}
