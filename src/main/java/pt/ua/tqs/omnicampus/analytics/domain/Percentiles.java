package pt.ua.tqs.omnicampus.analytics.domain;

import java.util.List;

/** Nearest-rank percentiles of recorded values (SCRUM-85): always one of the values, never an interpolation. */
public final class Percentiles {

    private Percentiles() {
    }

    /** The {@code percent}-th percentile of the sorted values, or null when there are none. */
    public static Long of(List<Long> sorted, int percent) {
        if (sorted.isEmpty()) {
            return null;
        }
        int rank = (int) Math.ceil(percent / 100.0 * sorted.size());
        return sorted.get(Math.max(rank, 1) - 1);
    }
}
