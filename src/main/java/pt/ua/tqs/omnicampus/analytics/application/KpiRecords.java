package pt.ua.tqs.omnicampus.analytics.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.FineRow;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Fleet;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.PlanSpan;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.RideSpan;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.TicketSpan;

/**
 * The records the KPIs are computed from (BR-34), read from what the other modules stored. The analytics module only
 * reads them (Product Specification, modules).
 */
public interface KpiRecords {

    Fleet fleet();

    /** The rides that were in progress at some time from {@code start} to {@code end}. */
    List<RideSpan> rides(Instant start, Instant end);

    /** The plans that held their bike on some day from {@code from} to {@code to}. */
    List<PlanSpan> plans(LocalDate from, LocalDate to);

    /**
     * The tickets that were open at some time from {@code start} to {@code end}, of the bikes still in the fleet. The
     * tickets of retired bikes are left out, as those bikes are not in {@link #fleet()}: retiring a bike does not close
     * its ticket and the time of the retirement is not recorded, so their downtime would never end.
     */
    List<TicketSpan> openTickets(Instant start, Instant end);

    /** The tickets closed from {@code start} (included) to {@code end} (excluded). */
    List<TicketSpan> closedTickets(Instant start, Instant end);

    /** The fines issued from {@code start} (included) to {@code end} (excluded). */
    List<FineRow> fines(Instant start, Instant end);

    /** The active plans now, per plan type. */
    List<PlanCount> activePlans();

    /** The requests waiting now, per plan type and priority tier. */
    List<WaitingCount> waitingList();

    record PlanCount(String planType, long plans) {
    }

    record WaitingCount(String planType, int tier, long requests) {
    }
}
