package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.context.ApplicationEventPublisher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.PlanBikeFreed;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.BikeRequest;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.dto.NotChargingDockResponse;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.ChargingRules;

class BikeServiceTest {

    private static final int DOCKS = 12;
    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

    private final BikeRepository bikes = mock(BikeRepository.class);
    private final TerminalRepository terminals = mock(TerminalRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final BikeService service = new BikeService(bikes, terminals, new ChargingRules(Duration.ofMinutes(60)),
        Clock.fixed(NOW, ZoneOffset.UTC), events);

    private Terminal library;

    @BeforeEach
    void setUp() {
        library = new Terminal("t-1", "Library", DOCKS, 40.63, -8.65);
        when(terminals.findByIdForUpdate("t-1")).thenReturn(Optional.of(library));
        when(bikes.saveAndFlush(any(Bike.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static BikeRequest request(String frame) {
        return new BikeRequest(frame, BikeType.E_BIKE, BikeUsage.SHORT, "t-1");
    }

    @Test
    @DisplayName("A bike registered at a terminal with a free dock is created in MAINTENANCE")
    void testRegisterInMaintenance() {
        BikeResponse response = service.register(request(" uvs-0042 "));

        assertThat(response.state()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(response.frameNumber()).isEqualTo("UVS-0042");
        assertThat(response.terminalId()).isEqualTo("t-1");
    }

    @Test
    @DisplayName("A frame number already registered, in any case, is rejected")
    void testDuplicateFrameNumber() {
        when(bikes.existsByFrameNumberIgnoreCase("UVS-0042")).thenReturn(true);

        assertThatThrownBy(() -> service.register(request("uvs-0042")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("frame number already in use");
        verify(bikes, never()).saveAndFlush(any());
    }

    @ParameterizedTest(name = "{0} bikes docked out of 12 -> accepted={1}")
    @DisplayName("A bike is docked only below the number of docks (BR-05)")
    @CsvSource({"0, true", "11, true", "12, false", "13, false"})
    void testTerminalCapacity(long docked, boolean accepted) {
        when(bikes.countByTerminalId("t-1")).thenReturn(docked);

        if (accepted) {
            assertThat(service.register(request("UVS-0042")).state()).isEqualTo(BikeState.MAINTENANCE);
        } else {
            assertThatThrownBy(() -> service.register(request("UVS-0042")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("terminal is full");
            verify(bikes, never()).saveAndFlush(any());
        }
    }

    @Test
    @DisplayName("A bike cannot be docked at an inactive terminal (BR-05)")
    void testInactiveTerminal() {
        library.setActive(false);

        assertThatThrownBy(() -> service.register(request("UVS-0042")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("terminal is not active");
    }

    @Test
    @DisplayName("An unknown terminal is reported as not found")
    void testUnknownTerminal() {
        BikeRequest unknown = new BikeRequest("UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, "nope");
        when(terminals.findByIdForUpdate("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.register(unknown))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessage("terminal not found");
    }

    @Test
    @DisplayName("Losing a race on the frame-number index is reported as a duplicate")
    void testFrameNumberRace() {
        when(bikes.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("x",
            new RuntimeException("duplicate key value violates unique constraint \"uq_bikes_frame_number\"")));

        assertThatThrownBy(() -> service.register(request("UVS-0042")))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("frame number already in use");
    }

    @Test
    @DisplayName("Any other integrity violation is not disguised as a duplicate")
    void testOtherViolationIsRethrown() {
        when(bikes.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("x",
            new RuntimeException("insert or update on table \"bikes\" violates foreign key constraint")));

        assertThatThrownBy(() -> service.register(request("UVS-0042")))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("An unknown bike is reported as not found")
    void testGetUnknownBike() {
        when(bikes.findById("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get("nope"))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessage("bike not found");
    }

    @Test
    @DisplayName("The docks not charging are the bikes whose battery has not risen for 60 minutes (BR-10)")
    void testNotChargingDocks() {
        Bike flat = Bike.register("b-9", "UVS-0099", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(flat, "batteryPct", 40);
        ReflectionTestUtils.setField(flat, "batteryRoseAt", NOW.minus(Duration.ofMinutes(75)));
        when(bikes.findNotCharging(NOW.minus(Duration.ofMinutes(60)))).thenReturn(List.of(flat));

        List<NotChargingDockResponse> docks = service.notChargingDocks();

        assertThat(docks).singleElement().satisfies(dock -> {
            assertThat(dock.terminalId()).isEqualTo("t-1");
            assertThat(dock.terminalName()).isEqualTo("Library");
            assertThat(dock.bikeId()).isEqualTo("b-9");
            assertThat(dock.frameNumber()).isEqualTo("UVS-0099");
            assertThat(dock.batteryPct()).isEqualTo(40);
            assertThat(dock.batteryUnchangedSince()).isEqualTo(NOW.minus(Duration.ofMinutes(75)));
        });
    }

    @Test
    @DisplayName("A ticket opened for a bike is recorded on it; a concurrent change is refused to be retried")
    void testTicketOpened() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        ReflectionTestUtils.setField(bike, "state", BikeState.AVAILABLE);
        when(bikes.findById("b-1")).thenReturn(Optional.of(bike));

        assertThat(service.ticketOpened("b-1").state()).isEqualTo(BikeState.MAINTENANCE);
        assertThatThrownBy(() -> service.ticketOpened("nope")).isInstanceOf(ResourceNotFoundException.class);

        when(bikes.saveAndFlush(any(Bike.class))).thenThrow(new ObjectOptimisticLockingFailureException(Bike.class, "b-1"));
        assertThatThrownBy(() -> service.ticketOpened("b-1"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("bike was changed by another request, try again");
    }

    @Test
    @DisplayName("The operator's lifecycle commands change the stored bike (SCRUM-72)")
    void testLifecycleCommands() {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.SHORT, library);
        when(bikes.findById("b-1")).thenReturn(Optional.of(bike));

        assertThat(service.activate("b-1").state()).isEqualTo(BikeState.AVAILABLE);
        assertThat(service.deactivate("b-1").state()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(service.retire("b-1").state()).isEqualTo(BikeState.RETIRED);
        assertThatThrownBy(() -> service.activate("b-1")).isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.retire("nope")).isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- SCRUM-55: a freed plan bike goes to the waiting list (BR-17)

    private Bike inMaintenance(String id, BikeUsage usage, BikeType type) {
        Bike bike = Bike.register(id, "UVS-" + id, type, usage, library);
        when(bikes.findById(id)).thenReturn(Optional.of(bike));
        return bike;
    }

    @Test
    @DisplayName("Activating a plan bike announces that it is free, for the waiting list")
    void testActivatingAPlanBikeAnnouncesIt() {
        inMaintenance("b-7", BikeUsage.PLAN, BikeType.CARGO_BIKE);

        service.activate("b-7");

        verify(events).publishEvent(new PlanBikeFreed("b-7", BikeType.CARGO_BIKE));
    }

    @Test
    @DisplayName("Activating a short-use bike announces nothing")
    void testActivatingAShortBikeAnnouncesNothing() {
        inMaintenance("b-8", BikeUsage.SHORT, BikeType.E_BIKE);

        service.activate("b-8");

        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("A free plan bike is held for the applicant it is offered to")
    void testHoldPlanBike() {
        Bike bike = inMaintenance("b-9", BikeUsage.PLAN, BikeType.E_BIKE);
        bike.activate();

        assertThat(service.holdPlanBike("b-9")).get().extracting(BikeResponse::state).isEqualTo(BikeState.RESERVED);
    }

    @Test
    @DisplayName("A plan bike that is no longer free is not held")
    void testHoldPlanBikeNoLongerFree() {
        inMaintenance("b-9", BikeUsage.PLAN, BikeType.E_BIKE);

        assertThat(service.holdPlanBike("b-9")).isEmpty();
        assertThat(service.holdPlanBike("unknown")).isEmpty();
    }
}
