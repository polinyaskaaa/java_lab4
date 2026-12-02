package ua.kpi.comsys.vthreads;

public class AgencyUnavailableException extends RuntimeException {

    public AgencyUnavailableException(String agencyName) {
        super(agencyName + ": agency unavailable");
    }
}
