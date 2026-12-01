package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.function.Consumer;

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

/** The operator commands of the bike lifecycle (SCRUM-72, BR-26), for every state: state-transition testing. */
class BikeLifecycleTest {

    private final Terminal library = new Terminal("t-1", "Library", 12, 40.63, -8.65);

    private Bike bike(BikeState state) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", state);
        return bike;
    }

    private static Consumer<Bike> command(String name) {
        return switch (name) {
            case "activate" -> Bike::activate;
            case "deactivate" -> Bike::deactivate;
            case "retire" -> Bike::retire;
            default -> throw new IllegalArgumentException(name);
        };
    }

    @ParameterizedTest(name = "{0} --{1}--> {2}")
    @DisplayName("Every operator command from every state: valid transitions change the state, the others are refused")
    @CsvSource({
        "MAINTENANCE, activate, AVAILABLE",
        "AVAILABLE, activate, REFUSED",
        "RESERVED, activate, REFUSED",
        "IN_USE, activate, REFUSED",
        "RETIRED, activate, REFUSED",
        "AVAILABLE, deactivate, MAINTENANCE",
        "MAINTENANCE, deactivate, REFUSED",
        "RESERVED, deactivate, REFUSED",
        "IN_USE, deactivate, REFUSED",
        "RETIRED, deactivate, REFUSED",
        "AVAILABLE, retire, RETIRED",
        "MAINTENANCE, retire, RETIRED",
        "RESERVED, retire, REFUSED",
        "IN_USE, retire, REFUSED",
        "RETIRED, retire, REFUSED"
    })
    void testTransitions(BikeState from, String command, String expected) {
        Bike bike = bike(from);

        if ("REFUSED".equals(expected)) {
            assertThatThrownBy(() -> command(command).accept(bike))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageStartingWith("cannot move a bike from " + from);
            assertThat(bike.getState()).isEqualTo(from);
        } else {
            command(command).accept(bike);
            assertThat(bike.getState()).isEqualTo(BikeState.valueOf(expected));
        }
    }

    @Test
    @DisplayName("A bike with an open ticket cannot be activated (BR-26)")
    void testOpenTicketBlocksActivation() {
        Bike bike = bike(BikeState.AVAILABLE);
        bike.ticketOpened();

        assertThatThrownBy(bike::activate).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike has an open ticket");
        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
    }

    @Test
    @DisplayName("A retired bike leaves its dock; an activated or deactivated one stays where it is")
    void testDock() {
        Bike retired = bike(BikeState.MAINTENANCE);
        retired.retire();
        Bike activated = bike(BikeState.MAINTENANCE);
        activated.activate();

        assertThat(retired.getTerminal()).isNull();
        assertThat(activated.getTerminal()).isSameAs(library);
    }
}
