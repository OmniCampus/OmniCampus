package pt.ua.tqs.omnicampus.unit;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.plans.application.PlanService;
import pt.ua.tqs.omnicampus.plans.application.WaitingListSweeper;

class WaitingListSweeperTest {

    @Test
    @DisplayName("The sweep offers the free plan bikes of every type to the waiting list, so no offer is lost for good")
    void testSweepEveryType() {
        PlanService plans = mock(PlanService.class);

        new WaitingListSweeper(plans).sweep();

        for (BikeType type : BikeType.values()) {
            verify(plans).offerFreePlanBikes(type);
        }
    }
}
