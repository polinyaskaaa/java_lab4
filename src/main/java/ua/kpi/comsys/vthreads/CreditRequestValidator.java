package ua.kpi.comsys.vthreads;

import java.math.BigDecimal;
import java.util.regex.Pattern;

public final class CreditRequestValidator {

    public static final BigDecimal MIN_AMOUNT = new BigDecimal("1000.00");
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000.00");
    public static final int MIN_TERM_MONTHS = 1;
    public static final int MAX_TERM_MONTHS = 120;

    private static final Pattern TAX_ID = Pattern.compile("\\d{10}");
    private static final int MAX_AMOUNT_SCALE = 2;

    private CreditRequestValidator() {
    }

    public static void validate(CreditRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request cannot be null");
        }
        if (request.taxId() == null || !TAX_ID.matcher(request.taxId()).matches()) {
            throw new IllegalArgumentException("taxId must consist of exactly 10 digits");
        }

        BigDecimal amount = request.requestedAmount();
        if (amount == null) {
            throw new IllegalArgumentException("requestedAmount cannot be null");
        }
        if (amount.compareTo(MIN_AMOUNT) < 0 || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException("requestedAmount must be in range [1000.00, 1000000.00] UAH");
        }
        if (amount.stripTrailingZeros().scale() > MAX_AMOUNT_SCALE) {
            throw new IllegalArgumentException("requestedAmount must have at most 2 decimal places");
        }

        int term = request.termMonths();
        if (term < MIN_TERM_MONTHS || term > MAX_TERM_MONTHS) {
            throw new IllegalArgumentException("termMonths must be in range [1, 120]");
        }
    }
}
