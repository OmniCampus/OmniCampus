package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.PriorityTier;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;

class WaitingListRequestTest {

    private static final Instant NOW = Instant.parse("2026-12-02T09:00:00Z");
    /** How long an offer is valid (BR-18); the duration itself is configuration and tested where it is bound. */
    private static final Duration VALIDITY = Duration.ofHours(48);

    @ParameterizedTest(name = "{0}")
    @DisplayName("A request keeps the tier its applicant had when it was made (BR-16)")
    @EnumSource(PriorityTier.class)
    void testTierKept(PriorityTier tier) {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.MONTH, BikeType.E_BIKE, tier, NOW);

        assertThat(request.getPriorityTier()).isEqualTo(tier);
        assertThat(request.getStatus()).isEqualTo(WaitingStatus.WAITING);
        assertThat(request.getOfferedBikeId()).isNull();
    }

    @Test
    @DisplayName("A waiting request receives the offer of a bike, valid for 48 hours (BR-18)")
    void testOffer() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.YEAR, BikeType.CARGO_BIKE,
            PriorityTier.TIER_2, NOW);

        request.offer("b-1", NOW.plus(VALIDITY));

        assertThat(request.getStatus()).isEqualTo(WaitingStatus.OFFERED);
        assertThat(request.getOfferedBikeId()).isEqualTo("b-1");
        assertThat(request.getOfferExpiresAt()).isEqualTo(NOW.plus(VALIDITY));
    }

    @Test
    @DisplayName("A request that already has an offer cannot receive another")
    void testOnlyOneOffer() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.YEAR, BikeType.CARGO_BIKE,
            PriorityTier.TIER_2, NOW);
        request.offer("b-1", NOW.plus(VALIDITY));

        assertThatThrownBy(() -> request.offer("b-2", NOW.plus(VALIDITY)))
            .isInstanceOf(BusinessRuleViolationException.class);
        assertThat(request.getOfferedBikeId()).isEqualTo("b-1");
    }

    @ParameterizedTest(name = "answered after {0}h{1}m: accepted {2}")
    @CsvSource({"47, 59, true", "48, 0, false"})
    @DisplayName("An offer is accepted until its 48 hours are over, and not a minute later (BR-18)")
    void testAcceptWithinValidity(int hours, int minutes, boolean accepted) {
        WaitingListRequest request = offered();
        Instant answer = NOW.plus(Duration.ofHours(hours)).plus(Duration.ofMinutes(minutes));

        if (accepted) {
            request.accept(answer);
            assertThat(request.getStatus()).isEqualTo(WaitingStatus.ACTIVE);
            assertThat(request.getOfferedBikeId()).isNull();
            assertThat(request.getOfferExpiresAt()).isNull();
        } else {
            assertThatThrownBy(() -> request.accept(answer))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("offer has expired");
            assertThat(request.getStatus()).isEqualTo(WaitingStatus.OFFERED);
        }
    }

    @Test
    @DisplayName("A declined offer leaves the list, so the bike goes to the next applicant (BR-18)")
    void testDecline() {
        WaitingListRequest request = offered();

        request.decline(NOW.plus(Duration.ofHours(1)));

        assertThat(request.getStatus()).isEqualTo(WaitingStatus.WITHDRAWN);
        assertThat(request.getOfferedBikeId()).isNull();
    }

    @Test
    @DisplayName("An offer not answered in time ends as EXPIRED (BR-18)")
    void testExpire() {
        WaitingListRequest request = offered();

        request.expire();

        assertThat(request.getStatus()).isEqualTo(WaitingStatus.EXPIRED);
        assertThat(request.getOfferedBikeId()).isNull();
    }

    @Test
    @DisplayName("Only an open offer can be accepted, declined or expired, so no answer counts twice")
    void testOnlyAnOpenOfferIsAnswered() {
        WaitingListRequest expired = offered();
        expired.expire();
        WaitingListRequest declined = offered();
        declined.decline(NOW.plus(Duration.ofHours(1)));

        assertThatThrownBy(() -> expired.accept(NOW))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("offer is no longer open");
        assertThatThrownBy(() -> declined.decline(NOW))
            .isInstanceOf(BusinessRuleViolationException.class).hasMessage("offer is no longer open");
        assertThatThrownBy(expired::expire).isInstanceOf(BusinessRuleViolationException.class);
    }

    private static WaitingListRequest offered() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.YEAR, BikeType.CARGO_BIKE,
            PriorityTier.TIER_2, NOW);
        request.offer("b-1", NOW.plus(VALIDITY));
        return request;
    }

    @ParameterizedTest(name = "rank {0}")
    @DisplayName("A tier is found from its rank, 1 to 4")
    @EnumSource(PriorityTier.class)
    void testTierOfRank(PriorityTier tier) {
        assertThat(PriorityTier.ofRank(tier.rank())).isEqualTo(tier);
    }

    @Test
    @DisplayName("A rank outside 1 to 4 is not a tier")
    void testUnknownRank() {
        assertThatThrownBy(() -> PriorityTier.ofRank(5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PriorityTier.ofRank(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("A waiting request leaves the list as WITHDRAWN (SCRUM-86)")
    void testWithdrawWhileWaiting() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.MONTH, BikeType.E_BIKE,
            PriorityTier.TIER_3, NOW);

        request.withdraw();

        assertThat(request.getStatus()).isEqualTo(WaitingStatus.WITHDRAWN);
    }

    @Test
    @DisplayName("Leaving with an offer open gives the offer up (SCRUM-86, BR-18)")
    void testWithdrawWhileOffered() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.MONTH, BikeType.E_BIKE,
            PriorityTier.TIER_3, NOW);
        request.offer("b-1", NOW.plus(VALIDITY));

        request.withdraw();

        assertThat(request.getStatus()).isEqualTo(WaitingStatus.WITHDRAWN);
        assertThat(request.getOfferedBikeId()).isNull();
        assertThat(request.getOfferExpiresAt()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("A request that already left the list cannot be withdrawn, and keeps how it ended (SCRUM-86)")
    @EnumSource(value = WaitingStatus.class, names = {"ACTIVE", "EXPIRED", "WITHDRAWN"})
    void testWithdrawAfterTheEnd(WaitingStatus end) {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.MONTH, BikeType.E_BIKE,
            PriorityTier.TIER_3, NOW);
        request.offer("b-1", NOW.plus(VALIDITY));
        switch (end) {
            case ACTIVE -> request.accept(NOW);
            case EXPIRED -> request.expire();
            default -> request.decline(NOW);
        }

        assertThatThrownBy(request::withdraw)
            .isInstanceOf(BusinessRuleViolationException.class)
            .hasMessage("request is no longer in the waiting list");
        assertThat(request.getStatus()).isEqualTo(end);
    }
}
