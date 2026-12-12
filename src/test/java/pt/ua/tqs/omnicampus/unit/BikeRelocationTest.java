package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Terminal;

/** Relocating a bike between terminals (SCRUM-74, BR-28): state-transition testing of the bike in transit. */
class BikeRelocationTest {

    private static final Instant NOW = Instant.parse("2027-03-10T10:00:00Z");
    private static final AvailabilityCriteria CRITERIA = new AvailabilityCriteria(NOW.minusSeconds(300), 20);

    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);
    private final Terminal rectorate = new Terminal("t-2", "Rectorate", 12, 40.63, -8.66);

    private Bike bike(BikeUsage usage, BikeState state) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, usage, library);
        ReflectionTestUtils.setField(bike, "state", state);
        ReflectionTestUtils.setField(bike, "batteryPct", 80);
        ReflectionTestUtils.setField(bike, "lastTelemetryAt", NOW);
        return bike;
    }

    @ParameterizedTest(name = "{0} -> relocated: {1}")
    @DisplayName("Only AVAILABLE or MAINTENANCE bikes can be relocated; they keep their state and leave their dock")
    @CsvSource({"AVAILABLE, true", "MAINTENANCE, true", "RESERVED, false", "IN_USE, false", "RETIRED, false"})
    void testOnlyAvailableOrMaintenance(BikeState state, boolean relocated) {
        Bike bike = bike(BikeUsage.SHORT, state);

        if (relocated) {
            bike.startRelocation(rectorate);
            assertThat(bike.getState()).isEqualTo(state);
            assertThat(bike.getTerminal()).isNull();
            assertThat(bike.getRelocatingTo()).isEqualTo(rectorate);
            assertThat(bike.isInTransit()).isTrue();
        } else {
            assertThatThrownBy(() -> bike.startRelocation(rectorate))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("only AVAILABLE or MAINTENANCE bikes can be relocated");
            assertThat(bike.isInTransit()).isFalse();
        }
    }

    @Test
    @DisplayName("While in transit the bike is not offered and cannot be reserved")
    void testInTransitCannotBeReserved() {
        Bike bike = bike(BikeUsage.SHORT, BikeState.AVAILABLE);
        assertThat(bike.isAvailableForShortUse(CRITERIA)).isTrue();

        bike.startRelocation(rectorate);

        assertThat(bike.isAvailableForShortUse(CRITERIA)).isFalse();
        assertThatThrownBy(() -> bike.reserve(CRITERIA)).hasMessage(Bike.NOT_AVAILABLE);
        assertThatThrownBy(() -> bike.startRide(CRITERIA)).hasMessage(Bike.NOT_AVAILABLE);
    }

    @Test
    @DisplayName("Even docked at the target by telemetry, a bike in transit is not offered until its arrival is confirmed")
    void testTelemetryDoesNotConfirm() {
        Bike bike = bike(BikeUsage.SHORT, BikeState.AVAILABLE);
        bike.startRelocation(rectorate);
        ReflectionTestUtils.setField(bike, "terminal", rectorate);

        assertThat(bike.isAvailableForShortUse(CRITERIA)).isFalse();
    }

    @Test
    @DisplayName("A plan bike in transit is not held for a plan")
    void testPlanBikeInTransit() {
        Bike bike = bike(BikeUsage.PLAN, BikeState.AVAILABLE);
        bike.startRelocation(rectorate);

        assertThatThrownBy(bike::holdForPlan).hasMessage(Bike.NOT_AVAILABLE);
    }

    @Test
    @DisplayName("Once the operator confirms its arrival the bike is docked at the target and can be reserved again")
    void testArrival() {
        Bike bike = bike(BikeUsage.SHORT, BikeState.AVAILABLE);
        bike.startRelocation(rectorate);

        bike.confirmArrival();

        assertThat(bike.isInTransit()).isFalse();
        assertThat(bike.getTerminal()).isEqualTo(rectorate);
        assertThat(bike.getRelocatingTo()).isNull();
        assertThat(bike.isAvailableForShortUse(CRITERIA)).isTrue();
    }

    @Test
    @DisplayName("A bike already in transit is not relocated again, and one not in transit has no arrival")
    void testTransitOnce() {
        Bike bike = bike(BikeUsage.SHORT, BikeState.MAINTENANCE);
        assertThatThrownBy(bike::confirmArrival).hasMessage("the bike is not in transit");

        bike.startRelocation(rectorate);

        assertThatThrownBy(() -> bike.startRelocation(library)).hasMessage("the bike is already in transit");
    }

    @Test
    @DisplayName("A bike is not relocated to the terminal where it is docked")
    void testSameTerminal() {
        Bike bike = bike(BikeUsage.SHORT, BikeState.AVAILABLE);

        assertThatThrownBy(() -> bike.startRelocation(library)).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("the bike is already at that terminal");
    }

    @Test
    @DisplayName("The operator's lifecycle commands wait for the arrival of a bike in transit")
    void testLifecycleWaitsForArrival() {
        Bike bike = bike(BikeUsage.SHORT, BikeState.MAINTENANCE);
        bike.startRelocation(rectorate);

        assertThatThrownBy(bike::activate).hasMessage("the bike is in transit");
        assertThatThrownBy(bike::retire).hasMessage("the bike is in transit");
        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
    }
}
