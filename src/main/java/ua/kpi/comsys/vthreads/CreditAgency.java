package ua.kpi.comsys.vthreads;

@FunctionalInterface
public interface CreditAgency {

    RiskScore fetchRiskScore(CreditRequest request) throws InterruptedException;
}
