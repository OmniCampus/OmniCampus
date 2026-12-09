package pt.ua.tqs.omnicampus.plans.application;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import pt.ua.tqs.omnicampus.plans.domain.AcademicCalendar;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;

/**
 * The configurable plan rules ({@code app.plans.*}, BR-11); the client sets them with SCRUM-84.
 *
 * @param timeZone the campus time zone, in which plans start and end on whole days
 * @param monthDays how long a MONTH plan lasts, in days (default 30)
 * @param monthPrice the price of a MONTH plan (default 15.00 EUR)
 * @param semesterPrice the price of a SEMESTER plan (default 60.00 EUR)
 * @param yearPrice the price of a YEAR plan (default 100.00 EUR)
 * @param deposit the refundable deposit every plan holds while it is active, and the cap of its late-return fine
 *     (BR-14, BR-20, default 50.00 EUR)
 * @param paymentValidity how long an unpaid plan holds its bike before it expires (BR-14, default 48 h)
 * @param semesterEnds the last day of each semester of the academic calendar
 * @param academicYearEnds the last day of each academic year
 * @param offerValidity how long an offer holds its plan bike before the next applicant gets it (BR-18, default 48h)
 */
@ConfigurationProperties("app.plans")
public record PlanRules(@DefaultValue("Europe/Lisbon") ZoneId timeZone, @DefaultValue("30") int monthDays,
                        @DefaultValue("15.00") BigDecimal monthPrice, @DefaultValue("60.00") BigDecimal semesterPrice,
                        @DefaultValue("100.00") BigDecimal yearPrice, @DefaultValue("50.00") BigDecimal deposit,
                        @DefaultValue("PT48H") Duration paymentValidity, List<LocalDate> semesterEnds,
                        List<LocalDate> academicYearEnds, @DefaultValue("PT48H") Duration offerValidity) {

    public PlanRules {
        semesterEnds = semesterEnds == null ? List.of() : List.copyOf(semesterEnds);
        academicYearEnds = academicYearEnds == null ? List.of() : List.copyOf(academicYearEnds);
    }

    public AcademicCalendar calendar() {
        return new AcademicCalendar(monthDays, semesterEnds, academicYearEnds);
    }

    public BigDecimal priceOf(PlanType type) {
        return switch (type) {
            case MONTH -> monthPrice;
            case SEMESTER -> semesterPrice;
            case YEAR -> yearPrice;
        };
    }
}
