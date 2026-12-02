package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class CreditRequestValidatorTest {

    private static final BigDecimal AMOUNT = new BigDecimal("50000.00");

    @Test
    @DisplayName("null request")
    void testNullRequest() {
        Exception ex = assertThrows(IllegalArgumentException.class, () -> CreditRequestValidator.validate(null));
        assertEquals("request cannot be null", ex.getMessage());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"123456789", "12345678901", "12345abcde", " 1234567890", "1234567890 ",
            "+123456789", "١٢٣٤٥٦٧٨٩٠"})
    @DisplayName("taxId must be exactly 10 ASCII digits")
    void testInvalidTaxId(String taxId) {
        Exception ex = assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(new CreditRequest(taxId, AMOUNT, 12)));
        assertEquals("taxId must consist of exactly 10 digits", ex.getMessage());
    }

    @Test
    @DisplayName("null amount")
    void testNullAmount() {
        Exception ex = assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(new CreditRequest("1234567890", null, 12)));
        assertEquals("requestedAmount cannot be null", ex.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"999.99", "0", "-5000", "1000000.01", "5000000"})
    @DisplayName("amount out of [1000.00, 1000000.00]")
    void testAmountOutOfRange(String amount) {
        Exception ex = assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(new CreditRequest("1234567890", new BigDecimal(amount), 12)));
        assertEquals("requestedAmount must be in range [1000.00, 1000000.00] UAH", ex.getMessage());
    }

    @Test
    @DisplayName("amount with more than 2 decimal places")
    void testAmountScale() {
        assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(new CreditRequest("1234567890", new BigDecimal("1500.005"), 12)));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 121, Integer.MAX_VALUE, Integer.MIN_VALUE})
    @DisplayName("termMonths out of [1, 120]")
    void testInvalidTerm(int term) {
        Exception ex = assertThrows(IllegalArgumentException.class,
                () -> CreditRequestValidator.validate(new CreditRequest("1234567890", AMOUNT, term)));
        assertEquals("termMonths must be in range [1, 120]", ex.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000.00", "1000", "1000000.00", "1000000", "250000.5", "1500.000"})
    @DisplayName("boundary amounts are valid")
    void testValidAmounts(String amount) {
        assertDoesNotThrow(() -> CreditRequestValidator.validate(
                new CreditRequest("0000000000", new BigDecimal(amount), 1)));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 60, 120})
    @DisplayName("boundary terms are valid")
    void testValidTerms(int term) {
        assertDoesNotThrow(() -> CreditRequestValidator.validate(new CreditRequest("9999999999", AMOUNT, term)));
    }
}
