package pt.ua.tqs.omnicampus.payments.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** BR-21: a no-show is free until the user has too many of them in the window, then it is fined a fixed amount. */
public final class NoShowFine {

    private NoShowFine() {
    }

    /**
     * The fine for the user whose last no-show was the {@code noShowsInWindow}-th in the window, in EUR with two
     * decimals: none below {@code fineFrom}, {@code amount} from there on.
     */
    public static BigDecimal amount(long noShowsInWindow, int fineFrom, BigDecimal amount) {
        BigDecimal fine = noShowsInWindow >= fineFrom ? amount : BigDecimal.ZERO;
        return fine.setScale(2, RoundingMode.HALF_UP);
    }
}
