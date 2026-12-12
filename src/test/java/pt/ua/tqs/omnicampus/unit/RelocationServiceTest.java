package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.PlanBikeFreed;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.fleet.application.RelocationService;
import pt.ua.tqs.omnicampus.fleet.domain.BikeRelocation;
import pt.ua.tqs.omnicampus.fleet.infrastructure.BikeRelocationRepository;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.service.TerminalService;
import pt.ua.tqs.omnicampus.service.UserService;

/** SCRUM-74: what the arrival of a relocated bike announces to the waiting list (SCRUM-55). */
class RelocationServiceTest {

    private static final Instant NOW = Instant.parse("2027-03-10T10:00:00Z");

    private final BikeRepository bikes = mock(BikeRepository.class);
    private final BikeRelocationRepository relocations = mock(BikeRelocationRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final RelocationService service = new RelocationService(bikes, relocations, mock(TerminalService.class),
        mock(UserService.class), events, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(relocations.save(any(BikeRelocation.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void inTransit(BikeUsage usage, BikeState state) {
        Bike bike = Bike.register("b-1", "UVS-0042", BikeType.CARGO_BIKE, usage,
            new Terminal("t-1", "Library", 12, 40.63, -8.65));
        ReflectionTestUtils.setField(bike, "state", state);
        bike.startRelocation(new Terminal("t-2", "Rectorate", 12, 40.63, -8.66));
        when(bikes.findById("b-1")).thenReturn(Optional.of(bike));
        when(relocations.findByBikeIdAndArrivedAtIsNull("b-1")).thenReturn(Optional.of(
            BikeRelocation.start("r-1", "b-1", "t-1", "t-2", "op-1", NOW.minusSeconds(600))));
    }

    @Test
    @DisplayName("A free plan bike that arrives is announced, so it is offered to the waiting list first")
    void testPlanBikeArrives() {
        inTransit(BikeUsage.PLAN, BikeState.AVAILABLE);

        assertThat(service.arrive("b-1").arrivedAt()).isEqualTo(NOW);

        verify(events).publishEvent(new PlanBikeFreed("b-1", BikeType.CARGO_BIKE));
    }

    @ParameterizedTest(name = "{0} bike, {1}")
    @DisplayName("A plan bike in maintenance, or a short-use bike, announces nothing when it arrives")
    @CsvSource({"PLAN, MAINTENANCE", "SHORT, AVAILABLE"})
    void testOtherArrivals(BikeUsage usage, BikeState state) {
        inTransit(usage, state);

        service.arrive("b-1");

        verify(events, never()).publishEvent(any());
    }
}
