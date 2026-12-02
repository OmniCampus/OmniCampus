package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.PriorityTier;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;

class WaitingListRequestTest {

    private static final Instant NOW = Instant.parse("2026-12-02T09:00:00Z");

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
    @DisplayName("A waiting request receives the offer of a bike")
    void testOffer() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.YEAR, BikeType.CARGO_BIKE,
            PriorityTier.TIER_2, NOW);

        request.offer("b-1");

        assertThat(request.getStatus()).isEqualTo(WaitingStatus.OFFERED);
        assertThat(request.getOfferedBikeId()).isEqualTo("b-1");
    }

    @Test
    @DisplayName("A request that already has an offer cannot receive another")
    void testOnlyOneOffer() {
        WaitingListRequest request = WaitingListRequest.join("w-1", "u-1", PlanType.YEAR, BikeType.CARGO_BIKE,
            PriorityTier.TIER_2, NOW);
        request.offer("b-1");

        assertThatThrownBy(() -> request.offer("b-2")).isInstanceOf(BusinessRuleViolationException.class);
        assertThat(request.getOfferedBikeId()).isEqualTo("b-1");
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
}
