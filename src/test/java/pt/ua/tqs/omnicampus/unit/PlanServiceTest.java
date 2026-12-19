package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.OfferAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.PlanBikeFreed;
import pt.ua.tqs.omnicampus.domain.PriorityTier;
import pt.ua.tqs.omnicampus.dto.BikeResponse;
import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts.ChargeStep;
import pt.ua.tqs.omnicampus.payments.application.PaymentService;
import pt.ua.tqs.omnicampus.payments.domain.PaymentGatewayUnavailableException;
import pt.ua.tqs.omnicampus.plans.api.PlanResponse;
import pt.ua.tqs.omnicampus.plans.api.SubscribeRequest;
import pt.ua.tqs.omnicampus.plans.api.SubscriptionResponse;
import pt.ua.tqs.omnicampus.plans.application.ActivePlan;
import pt.ua.tqs.omnicampus.plans.application.PlanCheckout;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.domain.DepositStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanStatus;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.RentalPlan;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;
import pt.ua.tqs.omnicampus.plans.infrastructure.RentalPlanRepository;
import pt.ua.tqs.omnicampus.plans.infrastructure.WaitingListRepository;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;
import pt.ua.tqs.omnicampus.service.BikeService;
import pt.ua.tqs.omnicampus.service.PriorityClaimService;
import pt.ua.tqs.omnicampus.service.ReservationService;
import pt.ua.tqs.omnicampus.service.UserService;

class PlanServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-20T10:00:00Z");
    private static final String EMAIL = "ines@uvs.example";
    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");

    private final RentalPlanRepository plans = mock(RentalPlanRepository.class);
    private final WaitingListRepository waiting = mock(WaitingListRepository.class);
    private final BikeService bikes = mock(BikeService.class);
    private final UserService users = mock(UserService.class);
    private final ReservationService reservations = mock(ReservationService.class);
    private final PriorityClaimService claims = mock(PriorityClaimService.class);
    private final PlanCheckout checkout = mock(PlanCheckout.class);
    private final PaymentService payments = mock(PaymentService.class);
    private final PlanRules rules = new PlanRules(CAMPUS, 30, new BigDecimal("15.00"), new BigDecimal("60.00"),
        new BigDecimal("100.00"), Duration.ofHours(48),
        List.of(LocalDate.parse("2027-02-05")), List.of(LocalDate.parse("2027-07-31")), Duration.ofHours(48));
    private final PolicyService policy = mock(PolicyService.class);
    private final PlanService service = new PlanService(plans, waiting, bikes, users, reservations, claims, policy,
        checkout, payments, Clock.fixed(NOW, ZoneOffset.UTC));
    private final BikeResponse bike = new BikeResponse("b-1", "UVS-0042", BikeType.E_BIKE, BikeUsage.PLAN,
        BikeState.RESERVED, "t-1", 80, true, 40.6, -8.6, true, NOW);

    @BeforeEach
    void setUp() {
        when(users.lockedIdOf(EMAIL)).thenReturn("u-1");
        when(claims.tierOf("u-1")).thenReturn(PriorityTier.TIER_3);
        when(plans.save(any(RentalPlan.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(waiting.save(any(WaitingListRequest.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(policy.calendar()).thenReturn(rules.calendar());
        when(policy.planPrice(any())).thenAnswer(invocation -> rules.priceOf(invocation.getArgument(0)));
        when(policy.deposit()).thenReturn(new BigDecimal("50.00"));
        when(policy.timeZone()).thenReturn(CAMPUS);
        when(policy.paymentValidity()).thenReturn(Duration.ofHours(48));
        when(policy.offerValidity()).thenReturn(Duration.ofHours(48));
        when(policy.renewalWindowDays()).thenReturn(7);
    }

    @Test
    @DisplayName("With a free plan bike of the type, the plan waits for payment from today with that bike held (BR-14)")
    void testSubscribe() {
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.of(bike));

        SubscriptionResponse response = service.subscribe(EMAIL, new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE));

        assertThat(response.outcome()).isEqualTo(SubscriptionResponse.Outcome.PENDING_PAYMENT);
        PlanResponse plan = response.plan();
        assertThat(plan.status()).isEqualTo(PlanStatus.PENDING_PAYMENT);
        assertThat(plan.startDate()).isEqualTo(LocalDate.parse("2026-11-20"));
        assertThat(plan.endDate()).isEqualTo(LocalDate.parse("2026-12-19"));
        assertThat(plan.price()).isEqualTo(new BigDecimal("15.00"));
        assertThat(plan.depositAmount()).isEqualByComparingTo("50.00");
        assertThat(plan.depositStatus()).isNull();
        assertThat(plan.bikeId()).isEqualTo("b-1");
        assertThat(plan.frameNumber()).isEqualTo("UVS-0042");
        assertThat(response.waitingRequest()).isNull();
        verify(checkout).requireCard("u-1");
    }

    @Test
    @DisplayName("With no free plan bike of the type, the request joins the waiting list after those ahead of it")
    void testWaitingList() {
        when(bikes.holdFreePlanBike(BikeType.CARGO_BIKE)).thenReturn(Optional.empty());
        when(waiting.countAhead(any(), anyInt(), any(), any())).thenReturn(2L);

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
    @DisplayName("Subscribing asks the payments module's one unpaid-fine check before any bike is held (BR-23)")
    void testUnpaidFines() {
        doThrow(new BusinessRuleViolationException("unpaid fines")).when(reservations).expireNoShowAndRequireNoUnpaidFines("u-1");

        assertThatThrownBy(() -> service.subscribe(EMAIL, new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE)))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("unpaid fines");
        verify(reservations).expireNoShowAndRequireNoUnpaidFines("u-1");
        verify(bikes, never()).holdFreePlanBike(any());
        verify(waiting, never()).save(any());
    }

    @Test
    @DisplayName("A user's requests show the position of the one still waiting")
    void testOwnRequests() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.YEAR, BikeType.E_BIKE,
            PriorityTier.TIER_3, NOW);
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(waiting.findByUserIdOrderByRequestedAtDesc("u-1")).thenReturn(List.of(request));
        when(waiting.countAhead(BikeType.E_BIKE, 3, NOW, "w-1")).thenReturn(0L);

        assertThat(service.listOwnRequests(EMAIL)).singleElement()
            .satisfies(r -> assertThat(r.position()).isEqualTo(1))
            .satisfies(r -> assertThat(r.planType()).isEqualTo(PlanType.YEAR));
    }

    @Test
    @DisplayName("A user with an active plan or a waiting request cannot ask for another plan (BR-12)")
    void testOnePlanPerUser() {
        when(plans.existsByUserIdAndStatusIn("u-1", Set.of(PlanStatus.PENDING_PAYMENT, PlanStatus.ACTIVE)))
            .thenReturn(true);
        SubscribeRequest request = new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE);

        assertThatThrownBy(() -> service.subscribe(EMAIL, request))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("user already has an active plan or waiting request");

        when(plans.existsByUserIdAndStatusIn("u-1", Set.of(PlanStatus.PENDING_PAYMENT, PlanStatus.ACTIVE)))
            .thenReturn(false);
        when(waiting.existsByUserIdAndStatusIn(any(), any())).thenReturn(true);
        assertThatThrownBy(() -> service.subscribe(EMAIL, request))
            .hasMessage("user already has an active plan or waiting request");
        verify(bikes, never()).holdFreePlanBike(any());
    }

    @Test
    @DisplayName("The holder's active plan of a bike ends at the start of the day after its last day, campus time")
    void testActivePlanOf() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("15.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
        when(plans.findByUserIdAndBikeIdAndStatus("u-1", "b-1", PlanStatus.ACTIVE)).thenReturn(Optional.of(plan));

        assertThat(service.activePlanOf("u-1", "b-1"))
            .contains(new ActivePlan("p-1", LocalDate.parse("2026-12-20").atStartOfDay(CAMPUS).toInstant()));
        assertThat(service.activePlanOf("u-2", "b-1")).isEmpty();
    }

    @Test
    @DisplayName("A user lists their own plans with their bikes")
    void testListOwn() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("15.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(plans.findByUserIdOrderByCreatedAtDesc("u-1")).thenReturn(List.of(plan));
        when(bikes.get("b-1")).thenReturn(bike);

        assertThat(service.listOwn(EMAIL)).singleElement()
            .satisfies(p -> assertThat(p.frameNumber()).isEqualTo("UVS-0042"));
    }

    // ---- SCRUM-55: priority tiers (BR-16, BR-17)

    @Test
    @DisplayName("A request is stored with the applicant's tier at the time it is made")
    void testTierStoredOnRequest() {
        when(claims.tierOf("u-1")).thenReturn(PriorityTier.TIER_2);
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.empty());

        SubscriptionResponse response = service.subscribe(EMAIL, new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE));

        assertThat(response.waitingRequest().priorityTier()).isEqualTo(2);
        verify(waiting).countAhead(BikeType.E_BIKE, 2, NOW, response.waitingRequest().id());
    }

    @Test
    @DisplayName("While anyone waits for the type, a newcomer joins the list even if a plan bike looks free (BR-17)")
    void testQueueBeforeFreeBike() {
        when(waiting.existsByBikeTypeAndStatus(BikeType.E_BIKE, WaitingStatus.WAITING)).thenReturn(true);

        SubscriptionResponse response = service.subscribe(EMAIL, new SubscribeRequest(PlanType.YEAR, BikeType.E_BIKE));

        assertThat(response.outcome()).isEqualTo(SubscriptionResponse.Outcome.WAITING);
        verify(bikes, never()).holdFreePlanBike(any());
        verify(plans, never()).save(any());
    }

    private WaitingListRequest waitingRequest(String id, PriorityTier tier) {
        return WaitingListRequest.join(id, "u-" + id, PlanType.MONTH, BikeType.E_BIKE, tier, NOW);
    }

    private BikeResponse freeBike(String id) {
        return new BikeResponse(id, "UVS-" + id, BikeType.E_BIKE, BikeUsage.PLAN, BikeState.RESERVED, "t-1", 80, true,
            40.6, -8.6, true, NOW);
    }

    @Test
    @DisplayName("A freed plan bike goes to the first request for its type, and is held for that applicant")
    void testOfferToTheHeadOfTheList() {
        WaitingListRequest head = waitingRequest("w-2", PriorityTier.TIER_2);
        when(waiting.findNextForUpdate("E_BIKE")).thenReturn(Optional.of(head), Optional.empty());
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.of(freeBike("b-9")));

        service.offerFreedBike(new PlanBikeFreed("b-9", BikeType.E_BIKE));

        assertThat(head.getStatus()).isEqualTo(WaitingStatus.OFFERED);
        assertThat(head.getOfferedBikeId()).isEqualTo("b-9");
        verify(waiting).save(head);
    }

    @Test
    @DisplayName("Every free plan bike of the type goes to the next request, until bikes or requests run out")
    void testOfferEveryFreeBike() {
        WaitingListRequest first = waitingRequest("w-1", PriorityTier.TIER_1);
        WaitingListRequest second = waitingRequest("w-2", PriorityTier.TIER_3);
        when(waiting.findNextForUpdate("E_BIKE")).thenReturn(Optional.of(first), Optional.of(second), Optional.empty());
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.of(freeBike("b-1")),
            Optional.of(freeBike("b-2")));

        assertThat(service.offerFreePlanBikes(BikeType.E_BIKE)).isEqualTo(2);

        assertThat(first.getOfferedBikeId()).isEqualTo("b-1");
        assertThat(second.getOfferedBikeId()).isEqualTo("b-2");
    }

    @Test
    @DisplayName("With nobody waiting for the type, the freed bike stays free")
    void testNobodyWaiting() {
        when(waiting.findNextForUpdate("CARGO_BIKE")).thenReturn(Optional.empty());

        service.offerFreedBike(new PlanBikeFreed("b-9", BikeType.CARGO_BIKE));

        verify(bikes, never()).holdFreePlanBike(any());
        verify(waiting, never()).save(any());
    }

    @Test
    @DisplayName("If no free plan bike is left (taken in the meantime), the head of the list keeps waiting")
    void testNoFreeBikeLeft() {
        WaitingListRequest head = waitingRequest("w-2", PriorityTier.TIER_1);
        when(waiting.findNextForUpdate("E_BIKE")).thenReturn(Optional.of(head));
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.empty());

        assertThat(service.offerFreePlanBikes(BikeType.E_BIKE)).isZero();

        assertThat(head.getStatus()).isEqualTo(WaitingStatus.WAITING);
        verify(waiting, never()).save(any());
    }

    @Test
    @DisplayName("A newcomer who finds others waiting and a free plan bike joins the list, and the bike goes to the head")
    void testNewcomerFreesAForgottenBikeForTheHead() {
        WaitingListRequest head = waitingRequest("w-0", PriorityTier.TIER_3);
        when(waiting.existsByBikeTypeAndStatus(BikeType.E_BIKE, WaitingStatus.WAITING)).thenReturn(true);
        when(waiting.findNextForUpdate("E_BIKE")).thenReturn(Optional.of(head), Optional.empty());
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.of(freeBike("b-5")));

        SubscriptionResponse response = service.subscribe(EMAIL, new SubscribeRequest(PlanType.YEAR, BikeType.E_BIKE));

        assertThat(response.outcome()).isEqualTo(SubscriptionResponse.Outcome.WAITING);
        assertThat(head.getOfferedBikeId()).isEqualTo("b-5");
        verify(plans, never()).save(any());
    }

    @Test
    @DisplayName("A user with an offer cannot ask for another plan (BR-12)")
    void testOfferCountsAsOpenRequest() {
        when(waiting.existsByUserIdAndStatusIn("u-1", EnumSet.of(WaitingStatus.WAITING, WaitingStatus.OFFERED)))
            .thenReturn(true);

        assertThatThrownBy(() -> service.subscribe(EMAIL, new SubscribeRequest(PlanType.MONTH, BikeType.E_BIKE)))
            .hasMessage("user already has an active plan or waiting request");
    }

    // ---- SCRUM-56: accepting and declining an offer (BR-14, BR-18)

    private WaitingListRequest offeredRequest(String id, String userId) {
        WaitingListRequest request = WaitingListRequest.join(id, userId, PlanType.YEAR, BikeType.E_BIKE,
            PriorityTier.TIER_3, NOW);
        request.offer("b-9", NOW.plus(Duration.ofHours(48)));
        return request;
    }

    @Test
    @DisplayName("An offer made in time carries the bike and a deadline 48 hours ahead (BR-18)")
    void testOfferCarriesItsDeadline() {
        WaitingListRequest head = waitingRequest("w-1", PriorityTier.TIER_3);
        when(waiting.findNextForUpdate("E_BIKE")).thenReturn(Optional.of(head), Optional.empty());
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.of(freeBike("b-9")));

        service.offerFreePlanBikes(BikeType.E_BIKE);

        assertThat(head.getOfferExpiresAt()).isEqualTo(NOW.plus(rules.offerValidity()));
        assertThat(head.getOfferExpiresAt()).isEqualTo(Instant.parse("2026-11-22T10:00:00Z"));
    }

    @Test
    @DisplayName("Accepting an offer holds the plan of the offered bike for its payment (BR-14, SCRUM-52)")
    void testAcceptOffer() {
        WaitingListRequest offer = offeredRequest("w-1", "u-1");
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(waiting.findByIdForUpdate("w-1")).thenReturn(Optional.of(offer));
        when(bikes.get("b-9")).thenReturn(freeBike("b-9"));

        PlanResponse plan = service.acceptOffer(EMAIL, "w-1");

        assertThat(plan.status()).isEqualTo(PlanStatus.PENDING_PAYMENT);
        assertThat(plan.bikeId()).isEqualTo("b-9");
        assertThat(plan.planType()).isEqualTo(PlanType.YEAR);
        assertThat(plan.startDate()).isEqualTo(LocalDate.parse("2026-11-20"));
        assertThat(plan.price()).isEqualTo(new BigDecimal("100.00"));
        assertThat(offer.getStatus()).isEqualTo(WaitingStatus.ACTIVE);
        verify(checkout).requireCard("u-1");
        verify(waiting).save(offer);
    }

    @Test
    @DisplayName("Accepting an offer expires an overdue no-show and checks unpaid fines before holding the bike (BR-23)")
    void testAcceptOfferUnpaidFines() {
        WaitingListRequest offer = offeredRequest("w-1", "u-1");
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(waiting.findByIdForUpdate("w-1")).thenReturn(Optional.of(offer));
        doThrow(new BusinessRuleViolationException("unpaid fines"))
            .when(reservations).expireNoShowAndRequireNoUnpaidFines("u-1");

        assertThatThrownBy(() -> service.acceptOffer(EMAIL, "w-1"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("unpaid fines");
        verify(reservations).expireNoShowAndRequireNoUnpaidFines("u-1");
        verify(bikes, never()).get(any());
        verify(checkout, never()).requireCard(any());
    }

    @Test
    @DisplayName("An offer can only be answered by its applicant (BR-02)")
    void testOnlyItsApplicantAnswers() {
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(waiting.findByIdForUpdate("w-1")).thenReturn(Optional.of(offeredRequest("w-1", "u-2")));

        assertThatThrownBy(() -> service.acceptOffer(EMAIL, "w-1"))
            .isInstanceOf(OfferAccessDeniedException.class);
        assertThatThrownBy(() -> service.declineOffer(EMAIL, "w-1"))
            .isInstanceOf(OfferAccessDeniedException.class);
        verify(plans, never()).save(any());
    }

    @Test
    @DisplayName("An offer whose 48 hours are over cannot be accepted, and no plan is created (BR-18)")
    void testAcceptExpiredOffer() {
        WaitingListRequest offer = WaitingListRequest.join("w-1", "u-1", PlanType.YEAR, BikeType.E_BIKE,
            PriorityTier.TIER_3, NOW);
        offer.offer("b-9", NOW);
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(waiting.findByIdForUpdate("w-1")).thenReturn(Optional.of(offer));

        assertThatThrownBy(() -> service.acceptOffer(EMAIL, "w-1"))
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("offer has expired");
        verify(plans, never()).save(any());
    }

    @Test
    @DisplayName("A declined offer releases its bike, and the next applicant receives it (BR-18)")
    void testDeclineOffer() {
        WaitingListRequest offer = offeredRequest("w-1", "u-1");
        WaitingListRequest next = waitingRequest("w-2", PriorityTier.TIER_4);
        when(users.idOf(EMAIL)).thenReturn("u-1");
        when(waiting.findByIdForUpdate("w-1")).thenReturn(Optional.of(offer));
        when(waiting.findNextForUpdate("E_BIKE")).thenReturn(Optional.of(next), Optional.empty());
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.of(freeBike("b-9")));

        service.declineOffer(EMAIL, "w-1");

        assertThat(offer.getStatus()).isEqualTo(WaitingStatus.WITHDRAWN);
        verify(bikes).releasePlanHold("b-9");
        assertThat(next.getOfferedBikeId()).isEqualTo("b-9");
    }

    @Test
    @DisplayName("An offer not answered in 48 hours is EXPIRED when the list is processed, and the bike moves on (BR-18)")
    void testExpiredOfferIsSwept() {
        WaitingListRequest stale = offeredRequest("w-1", "u-1");
        WaitingListRequest next = waitingRequest("w-2", PriorityTier.TIER_4);
        when(waiting.findExpiredOffersForUpdate("E_BIKE", NOW)).thenReturn(List.of(stale));
        when(waiting.findNextForUpdate("E_BIKE")).thenReturn(Optional.of(next), Optional.empty());
        when(bikes.holdFreePlanBike(BikeType.E_BIKE)).thenReturn(Optional.of(freeBike("b-9")));

        assertThat(service.offerFreePlanBikes(BikeType.E_BIKE)).isEqualTo(1);

        assertThat(stale.getStatus()).isEqualTo(WaitingStatus.EXPIRED);
        verify(bikes).releasePlanHold("b-9");
        assertThat(next.getOfferedBikeId()).isEqualTo("b-9");
    }

    private RentalPlan paidPlan(String id) {
        RentalPlan plan = RentalPlan.subscribe(id, "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("60.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
        plan.activate();
        return plan;
    }

    @Test
    @DisplayName("Paying the plan activates it with the deposit held (BR-14)")
    void testPayAuthorised() {
        ChargeStep step = new ChargeStep("pay-1", "tok_visa", new BigDecimal("110.00"), "plan-p-1-0", true);
        when(checkout.beginCharge(EMAIL, "p-1")).thenReturn(step);
        when(payments.send(step)).thenReturn(ChargeOutcome.AUTHORISED);
        RentalPlan plan = paidPlan("p-1");
        when(checkout.settleCharge("pay-1", ChargeOutcome.AUTHORISED)).thenReturn(plan);
        when(bikes.get("b-1")).thenReturn(bike);

        PlanResponse paid = service.pay(EMAIL, "p-1");

        assertThat(paid.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(paid.depositStatus()).isEqualTo(DepositStatus.HELD);
        assertThat(paid.depositAmount()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("A declined charge leaves the plan waiting for payment, and the user is told \"payment declined\"")
    void testPayDeclined() {
        ChargeStep step = new ChargeStep("pay-1", "tok_declined", new BigDecimal("110.00"), "plan-p-1-0", true);
        when(checkout.beginCharge(EMAIL, "p-1")).thenReturn(step);
        when(payments.send(step)).thenReturn(ChargeOutcome.DECLINED);
        when(checkout.settleCharge("pay-1", ChargeOutcome.DECLINED)).thenReturn(
            RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
                rules.calendar(), new BigDecimal("60.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW));

        assertThatThrownBy(() -> service.pay(EMAIL, "p-1"))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("payment declined");
    }

    @Test
    @DisplayName("When the gateway does not answer, the user is told to try again later (BR-25)")
    void testPayNoAnswer() {
        ChargeStep step = new ChargeStep("pay-1", "tok_timeout_once", new BigDecimal("110.00"), "plan-p-1-0", true);
        when(checkout.beginCharge(EMAIL, "p-1")).thenReturn(step);
        when(payments.send(step)).thenReturn(ChargeOutcome.PENDING);
        when(checkout.settleCharge("pay-1", ChargeOutcome.PENDING)).thenReturn(
            RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.SEMESTER, LocalDate.parse("2026-11-20"),
                rules.calendar(), new BigDecimal("60.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW));

        assertThatThrownBy(() -> service.pay(EMAIL, "p-1"))
            .isInstanceOf(PaymentGatewayUnavailableException.class)
            .hasMessage("payment gateway did not answer, try again later");
    }

    /** A MONTH plan from 2026-11-20 to 2026-12-19, paid; its renewal runs to 2027-01-18. */
    private RentalPlan paidMonthPlan() {
        RentalPlan plan = RentalPlan.subscribe("p-1", "u-1", "b-1", PlanType.MONTH, LocalDate.parse("2026-11-20"),
            rules.calendar(), new BigDecimal("15.00"), new BigDecimal("50.00"), Duration.ofHours(48), NOW);
        plan.activate();
        return plan;
    }

    private ChargeStep renewalCharged(ChargeOutcome outcome) {
        when(checkout.renewable(EMAIL, "p-1", 7)).thenReturn(paidMonthPlan());
        when(bikes.get("b-1")).thenReturn(bike);
        ChargeStep step = new ChargeStep("pay-3", "tok_visa", new BigDecimal("15.00"), "renewal-plan-p-1-0", true);
        when(checkout.beginRenewal(EMAIL, "p-1", new BigDecimal("15.00"), 7)).thenReturn(step);
        when(payments.send(step)).thenReturn(outcome);
        RentalPlan settled = paidMonthPlan();
        if (outcome == ChargeOutcome.AUTHORISED) {
            settled.renew(LocalDate.parse("2027-01-18"), new BigDecimal("15.00"));
        }
        when(checkout.settleRenewal("pay-3", outcome, LocalDate.parse("2027-01-18"))).thenReturn(settled);
        return step;
    }

    @Test
    @DisplayName("A renewal charges the price of another month and ends the plan a month later (BR-15)")
    void testRenew() {
        renewalCharged(ChargeOutcome.AUTHORISED);

        PlanResponse renewed = service.renew(EMAIL, "p-1");

        assertThat(renewed.endDate()).isEqualTo(LocalDate.parse("2027-01-18"));
        assertThat(renewed.status()).isEqualTo(PlanStatus.ACTIVE);
        verify(waiting).existsByBikeTypeAndStatusAndPriorityTierLessThan(BikeType.E_BIKE, WaitingStatus.WAITING, 3);
    }

    @Test
    @DisplayName("An applicant with a higher priority waiting for the type stops the renewal before any charge (BR-15)")
    void testRenewHigherPriorityWaiting() {
        when(checkout.renewable(EMAIL, "p-1", 7)).thenReturn(paidMonthPlan());
        when(bikes.get("b-1")).thenReturn(bike);
        when(waiting.existsByBikeTypeAndStatusAndPriorityTierLessThan(BikeType.E_BIKE, WaitingStatus.WAITING, 3))
            .thenReturn(true);

        assertThatThrownBy(() -> service.renew(EMAIL, "p-1")).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("an applicant with a higher priority is waiting for this bike type");
        verify(checkout, never()).beginRenewal(any(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("A declined renewal tells the user \"payment declined\"")
    void testRenewDeclined() {
        renewalCharged(ChargeOutcome.DECLINED);

        assertThatThrownBy(() -> service.renew(EMAIL, "p-1")).isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("payment declined");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("With no answer or no gateway the user is told to try again later, and the plan is not renewed")
    @EnumSource(value = ChargeOutcome.class, names = {"PENDING", "FAILED"})
    void testRenewGatewayUnavailable(ChargeOutcome outcome) {
        renewalCharged(outcome);

        assertThatThrownBy(() -> service.renew(EMAIL, "p-1")).isInstanceOf(PaymentGatewayUnavailableException.class)
            .hasMessageContaining("try again later");
    }

    @Test
    @DisplayName("Closing the plan holds its deposit for the inspection, with no call to the gateway (SCRUM-60)")
    void testCloseHoldsTheDeposit() {
        RentalPlan closed = paidPlan("p-1");
        closed.close();
        when(checkout.closeReturned(EMAIL, "p-1")).thenReturn(closed);
        when(bikes.get("b-1")).thenReturn(bike);

        PlanResponse closedPlan = service.close(EMAIL, "p-1");

        assertThat(closedPlan.status()).isEqualTo(PlanStatus.CLOSED);
        assertThat(closedPlan.depositStatus()).isEqualTo(DepositStatus.HELD);
        verify(payments, never()).refund(any());
    }

    /** An inspection that leaves 50.00 EUR of the deposit to refund. */
    private ChargeStep inspectionWithRefund(String card) {
        ChargeStep refund = new ChargeStep("pay-2", card, new BigDecimal("50.00"), "refund-plan-p-1-0", true);
        RentalPlan inspected = paidPlan("p-1");
        inspected.close();
        inspected.inspect(NOW, new BigDecimal("50.00"));
        when(checkout.beginInspection("b-1", List.of()))
            .thenReturn(Optional.of(new PlanCheckout.Inspection(inspected, List.of(), Optional.of(refund))));
        return refund;
    }

    @Test
    @DisplayName("The inspection refunds what is left of the deposit (BR-14, BR-22)")
    void testInspectionRefunds() {
        ChargeStep refund = inspectionWithRefund("tok_visa");
        when(payments.refund(refund)).thenReturn(ChargeOutcome.AUTHORISED);
        RentalPlan refunded = paidPlan("p-1");
        refunded.close();
        refunded.inspect(NOW, new BigDecimal("50.00"));
        refunded.refundDeposit();
        when(checkout.settleRefund("pay-2", ChargeOutcome.AUTHORISED)).thenReturn(refunded);

        PlanCheckout.Inspection inspection = service.inspectReturn("b-1", List.of()).orElseThrow();

        assertThat(inspection.plan().getDepositStatus()).isEqualTo(DepositStatus.REFUNDED);
        assertThat(inspection.refund()).isEmpty();
    }

    @Test
    @DisplayName("A refused refund leaves the deposit held, and the operator is told the refund was declined")
    void testInspectionRefundDeclined() {
        ChargeStep refund = inspectionWithRefund("tok_declined");
        when(payments.refund(refund)).thenReturn(ChargeOutcome.DECLINED);
        when(checkout.settleRefund("pay-2", ChargeOutcome.DECLINED)).thenReturn(paidPlan("p-1"));

        assertThatThrownBy(() -> service.inspectReturn("b-1", List.of()))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("deposit refund declined");
    }

    @Test
    @DisplayName("A bike with no plan return to inspect makes no call to the gateway")
    void testInspectionWithoutPlan() {
        when(checkout.beginInspection("b-1", List.of())).thenReturn(Optional.empty());

        assertThat(service.inspectReturn("b-1", List.of())).isEmpty();
        verify(payments, never()).refund(any());
    }
}
