package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.GeoDistance;

class GeoDistanceTest {

    @Test
    @DisplayName("Distances between campus points are in meters: zero for the same point, symmetric")
    void testDistance() {
        // One thousandth of a degree of latitude is about 111 m.
        assertThat(GeoDistance.meters(40.630, -8.659, 40.631, -8.659)).isCloseTo(111.2, within(0.5));
        assertThat(GeoDistance.meters(40.630, -8.659, 40.630, -8.659)).isZero();
        assertThat(GeoDistance.meters(40.630, -8.659, 40.640, -8.650))
            .isCloseTo(GeoDistance.meters(40.640, -8.650, 40.630, -8.659), within(1e-6));
    }
}
