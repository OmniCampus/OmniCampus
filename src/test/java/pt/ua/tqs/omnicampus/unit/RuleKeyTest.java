package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.policy.domain.InvalidRuleValueException;
import pt.ua.tqs.omnicampus.policy.domain.RuleKey;

/** BR-33: every rule validates its values and returns them in the one canonical form the code reads. */
class RuleKeyTest {

    @ParameterizedTest(name = "{0} = {1} -> {2}")
    @DisplayName("A valid value is accepted in canonical form")
    @CsvSource({
        "MAX_SHORT_RESERVATION, 90, 90",
        "MAX_SHORT_RESERVATION, ' 120 ', 120",
        "DEPOSIT, 55, 55.00",
        "DEPOSIT, 0, 0.00",
        "OVERTIME_FINE_PER_BLOCK, 0.75, 0.75",
        "TERMINAL_ALLOWED_CAPACITY, 1, 1",
        "TERMINAL_ALLOWED_CAPACITY, 50, 50",
        "SEMESTER_END, 2027-02-05, 2027-02-05",
        "CARGO_BIKE_GROUPS, staff, STAFF",
        "CARGO_BIKE_GROUPS, 'student,staff', 'STAFF,STUDENT'"})
    void testValidValue(RuleKey key, String raw, String canonical) {
        assertThat(key.canonical(raw)).isEqualTo(canonical);
    }

    @ParameterizedTest(name = "{0} = {1}")
    @DisplayName("The boundary values outside each rule are rejected")
    @CsvSource({
        "MAX_SHORT_RESERVATION, 0",
        "MAX_SHORT_RESERVATION, -1",
        "MAX_SHORT_RESERVATION, ninety",
        "DEPOSIT, -5",
        "DEPOSIT, 1.234",
        "OVERTIME_FINE_PER_BLOCK, -1",
        "TERMINAL_ALLOWED_CAPACITY, 0",
        "TERMINAL_ALLOWED_CAPACITY, 51",
        "TERMINAL_ALLOWED_CAPACITY, 99",
        "SEMESTER_END, 2027-13-01",
        "CARGO_BIKE_GROUPS, ''",
        "CARGO_BIKE_GROUPS, TEACHER"})
    void testInvalidValue(RuleKey key, String raw) {
        assertThatThrownBy(() -> key.canonical(raw)).isInstanceOf(InvalidRuleValueException.class);
    }

    @Test
    @DisplayName("An unknown rule key is a 404")
    void testUnknownKey() {
        assertThatThrownBy(() -> RuleKey.ofSlug("free-bikes-for-all"))
            .isInstanceOf(ResourceNotFoundException.class).hasMessage("rule not found");
    }
}
