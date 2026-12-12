package pt.ua.tqs.omnicampus.analytics.api;

import java.time.LocalDate;
import java.util.List;

import pt.ua.tqs.omnicampus.analytics.application.KpiRecords.PlanCount;
import pt.ua.tqs.omnicampus.analytics.application.KpiRecords.WaitingCount;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Availability;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Fines;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Repairs;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Uses;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Utilization;

/**
 * The business KPIs of a date range (SCRUM-83): utilization per day and bike type, availability against the target,
 * uses per day and terminal, repairs and fines of the range; active plans and the waiting list are named "now", because
 * they are read as they are now, whatever the range.
 */
public record BusinessKpisResponse(LocalDate from, LocalDate to, List<Utilization> utilization,
                                   Availability availability, List<Uses> usesPerDay, List<PlanCount> activePlansNow,
                                   List<WaitingCount> waitingListNow, Repairs repairs, Fines fines) {
}
