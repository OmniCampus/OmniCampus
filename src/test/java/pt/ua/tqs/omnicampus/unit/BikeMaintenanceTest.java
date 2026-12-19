package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Terminal;

/** A maintenance ticket and the bike lifecycle (SCRUM-76, BR-26). */
class BikeMaintenanceTest {

    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    private Bike bike(BikeState state) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", state);
        return bike;
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @DisplayName("A ticket takes an AVAILABLE bike out of service at once; others keep their state for now")
    @CsvSource({"AVAILABLE, MAINTENANCE", "MAINTENANCE, MAINTENANCE", "IN_USE, IN_USE", "RESERVED, RESERVED"})
    void testTicketOpened(BikeState before, BikeState after) {
        Bike bike = bike(before);

        bike.ticketOpened();

        assertThat(bike.getState()).isEqualTo(after);
        assertThat(bike.getOpenTickets()).isEqualTo(1);
    }

    @Test
    @DisplayName("A retired bike gets no ticket")
    void testRetired() {
        Bike bike = bike(BikeState.RETIRED);

        assertThatThrownBy(bike::ticketOpened)
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike is retired");
        assertThat(bike.getOpenTickets()).isZero();
    }

    @Test
    @DisplayName("A bike that got a ticket during its ride goes to MAINTENANCE when it is docked")
    void testDockedIntoMaintenance() {
        Bike bike = bike(BikeState.IN_USE);
        bike.ticketOpened();
        bike.ticketOpened();

        bike.dock(library);

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(bike.getOpenTickets()).isEqualTo(2);
    }

    @Test
    @DisplayName("A bike reserved for a short reservation cannot be ridden while it has an open ticket (BR-26)")
    void testReservedBikeWithTicket() {
        Bike bike = bike(BikeState.RESERVED);
        bike.ticketOpened();

        assertThatThrownBy(bike::startReservedRide)
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike has an open ticket");
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
        assertThat(bike.getTerminal()).isEqualTo(library);
    }

    @Test
    @DisplayName("A plan bike released from an offer with an open ticket goes to MAINTENANCE, not back to service (BR-26)")
    void testPlanHoldReleasedWithTicket() {
        Bike bike = bike(BikeState.RESERVED);
        ReflectionTestUtils.setField(bike, "usage", BikeUsage.PLAN);
        bike.ticketOpened();

        bike.releasePlanHold();

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(bike.getOpenTickets()).isEqualTo(1);
    }

    @Test
    @DisplayName("An unpaid plan that expires while its bike has an open ticket returns the bike to MAINTENANCE (BR-26)")
    void testExpiredPlanWithTicket() {
        Bike bike = bike(BikeState.RESERVED);
        ReflectionTestUtils.setField(bike, "usage", BikeUsage.PLAN);
        bike.ticketOpened();

        bike.releaseFromPlan();

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(bike.getOpenTickets()).isEqualTo(1);
    }

    @Test
    @DisplayName("A plan bike held for its holder cannot be ridden while it has an open ticket (BR-26)")
    void testPlanBikeWithTicket() {
        Bike bike = bike(BikeState.RESERVED);
        ReflectionTestUtils.setField(bike, "usage", BikeUsage.PLAN);
        bike.ticketOpened();

        assertThatThrownBy(bike::startReservedRide)
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike has an open ticket");
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
    }
}
