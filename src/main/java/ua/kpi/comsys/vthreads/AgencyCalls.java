package ua.kpi.comsys.vthreads;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;

final class AgencyCalls {

    static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);

    private AgencyCalls() {
    }

    static List<CreditAgency> checkAgencies(List<CreditAgency> agencies) {
        if (agencies == null || agencies.isEmpty()) {
            throw new IllegalArgumentException("agencies cannot be empty");
        }
        if (agencies.stream().anyMatch(agency -> agency == null)) {
            throw new IllegalArgumentException("agencies cannot contain null");
        }
        return List.copyOf(agencies);
    }

    static Duration checkTimeout(Duration timeout) {
        if (timeout == null || timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
        return timeout;
    }

    static void checkPoolSize(int poolSize) {
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be greater than 0");
        }
    }

    static List<Callable<RiskScore>> tasks(List<CreditAgency> agencies, CreditRequest request) {
        return agencies.stream()
                .<Callable<RiskScore>>map(agency -> () -> agency.fetchRiskScore(request))
                .toList();
    }

    static List<RiskScore> successful(List<Future<RiskScore>> futures) {
        return futures.stream()
                .filter(future -> future.state() == Future.State.SUCCESS)
                .map(Future::resultNow)
                .toList();
    }
}
