package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.payments.application.FineService;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.SubscribeRequest;
import pt.ua.tqs.omnicampus.plans.api.SubscriptionResponse;
import pt.ua.tqs.omnicampus.plans.application.ActivePlan;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;
import pt.ua.tqs.omnicampus.plans.infrastructure.RentalPlanRepository;
import pt.ua.tqs.omnicampus.plans.infrastructure.WaitingListRepository;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.UserService;

class PlanServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-20T10:00:00Z");
    private static final String EMAIL = "ines@uvs.example";
    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");

    private final RentalPlanRepository plans = mock(RentalPlanRepository.class);
    private final WaitingListRepository waiting = mock(WaitingListRepository.class);
    private final BikeService bikes = mock(BikeService.class);
    private final UserService users = mock(UserService.class);
    private final FineService fines = mock(FineService.class);
    private final PlanRules rules = new PlanRules(CAMPUS, 30, new BigDecimal("15.00"), new BigDecimal("60.00"),
        new BigDecimal("100.00"), List.of(LocalDate.parse("2027-02-05")), List.of(LocalDate.parse("2027-07-31")));
    private final PolicyService policy = mock(PolicyService.class);
    private final PlanService service = new PlanService(plans, waiting, bikes, users, fines, rules, policy,
        Clock.fixed(NOW, ZoneOffset.UTC));
    private final BikeResponse bike = new BikeResponse("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.PLAN,
        BikeState.RESERVED, "t-1", 80, true, 40.6, -8.6, true, NOW);

    @BeforeEach
    void setUp() {
        when(users.lockedIdOf(EMAIL)).thenReturn("u-1");
        when(plans.save(any(RentalPlan.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(waiting.save(any(WaitingListRequest.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(policy.calendar()).thenReturn(rules.calendar());
        when(policy.planPrice(any())).thenAnswer(invocation -> rules.priceOf(invocation.getArgument(0)));
    }

    @Test
    @DisplayName("With a free plan bike of the type, the plan is ACTIVE from today with that bike held (BR-13)")
    void testSubscribe() {
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.of(bike));

        SubscriptionResponse response = service.subscribe(EMAIL, new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE));

        assertThat(response.outcome()).isEqualTo(SubscriptionResponse.Outcome.ACTIVE);
        PlanResponse plan = response.plan();
        assertThat(plan.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(plan.startDate()).isEqualTo(LocalDate.parse("2026-11-20"));
        assertThat(plan.endDate()).isEqualTo(LocalDate.parse("2026-12-19"));
        assertThat(plan.price()).isEqualTo(new BigDecimal("15.00"));
        assertThat(plan.bikeId()).isEqualTo("b-1");
        assertThat(plan.frameNumber()).isEqualTo("UVS-0042");
        assertThat(response.waitingRequest()).isNull();
    }

    @Test
    @DisplayName("With no free plan bike of the type, the request joins the waiting list after those ahead of it")
    void testWaitingList() {
        when(bikes.holdFreePlanBike(BikeType.CARGO_BIKE)).thenReturn(Optional.empty());
        when(waiting.countAhead(any(), any(), any())).thenReturn(2L);

        SubscriptionResponse response = service.subscribe(EMAIL,
            new SubscribeRequest(PlanType.SEMESTER, BikeType.CARGO_BIKE));

        assertThat(response.outcome()).isEqualTo(SubscriptionResponse.Outcome.WAITING);
        assertThat(response.waitingRequest().status()).isEqualTo(WaitingStatus.WAITING);
        assertThat(response.waitingRequest().bikeType()).isEqualTo(BikeType.CARGO_BIKE);
        assertThat(response.waitingRequest().requestedAt()).isEqualTo(NOW);
        assertThat(response.waitingRequest().position()).isEqualTo(3);
        verify(plans, never()).save(any());
    }

    @Test
    @DisplayName("A user with an unpaid fine cannot ask for a plan (BR-23)")
    void testUnpaidFines() {
        when(fines.hasUnpaidFines("u-1")).thenReturn(true);

        assertThatThrownBy(() -> service.subscribe(EMAIL, new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE)))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("unpaid fines");
        verify(bikes, never()).holdFreePlanBike(any());
        verify(waiting, never()).save(any());
    }

    @Test
    @DisplayName("A user's requests show the position of the one still waiting")
    void testOwnRequests() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.YEAR, BikeType.E_BIKE, NOW);
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(waiting.findByUserIdOrderByRequestedAtDesc("u-1")).thenReturn(List.of(request));
        when(waiting.countAhead(BikeType.E_BIKE, NOW, "w-1")).thenReturn(0L);

        assertThat(service.listOwnRequests(EMAIL)).singleElement()
            .satisfies(r -> assertThat(r.position()).isEqualTo(1))
            .satisfies(r -> assertThat(r.planType()).isEqualTo(PlanType.YEAR));
    }

    @Test
    @DisplayName("A user with an active plan or a waiting request cannot ask for another plan (BR-12)")
    void testOnePlanPerUser() {
        when(plans.existsByUserIdAndStatus("u-1", PlanStatus.ACTIVE)).thenReturn(true);
        SubscribeRequest request = new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE);

        assertThatThrownBy(() -> service.subscribe(EMAIL, request))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("user already has an active plan or waiting request");

        when(plans.existsByUserIdAndStatus("u-1", PlanStatus.ACTIVE)).thenReturn(false);
        when(waiting.existsByUserIdAndStatusIn(any(), any())).thenReturn(true);
        assertThatThrownBy(() -> service.subscribe(EMAIL, request))
            .hasMessage("user already has an active plan or waiting request");
        verify(bikes, never()).holdFreePlanBike(any());
    }

    @Test
    @DisplayName("The holder's active plan of a bike ends at the start of the day after its last day, campus time")
    void testActivePlanOf() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("15.00"), NOW);
        when(plans.findByUserIdAndBikeIdAndStatus("u-1", "b-1", PlanStatus.ACTIVE)).thenReturn(Optional.of(plan));

        assertThat(service.activePlanOf("u-1", "b-1"))
            .contains(new ActivePlan("p-1", LocalDate.parse("2026-12-20").atStartOfDay(CAMPUS).toInstant()));
        assertThat(service.activePlanOf("u-2", "b-1")).isEmpty();
    }

    @Test
    @DisplayName("A user lists their own plans with their bikes")
    void testListOwn() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("15.00"), NOW);
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(plans.findByUserIdOrderByCreatedAtDesc("u-1")).thenReturn(List.of(plan));
        when(bikes.get("b-1")).thenReturn(bike);

        assertThat(service.listOwn(EMAIL)).singleElement()
            .satisfies(p -> assertThat(p.frameNumber()).isEqualTo("UVS-0042"));
    }
}
