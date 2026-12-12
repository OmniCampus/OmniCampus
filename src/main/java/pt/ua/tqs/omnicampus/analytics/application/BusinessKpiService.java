package pt.ua.tqs.omnicampus.analytics.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.analytics.api.BusinessKpisResponse;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Fleet;
import pt.ua.tqs.omnicampus.analytics.domain.KpiRange;
import pt.ua.tqs.omnicampus.domain.InvalidRequestException;
import pt.ua.tqs.omnicampus.policy.application.PolicyService;

/** The business KPIs of the client backoffice (SCRUM-83), computed from recorded events, never typed in (BR-34). */
@Service
public class BusinessKpiService {

    public static final String IN_THE_FUTURE = "the range must not end in the future";

    private final KpiRecords records;
    private final KpiRules rules;
    private final PolicyService policy;
    private final Clock clock;

    public BusinessKpiService(KpiRecords records, KpiRules rules, PolicyService policy, Clock clock) {
        this.records = records;
        this.rules = rules;
        this.policy = policy;
        this.clock = clock;
    }

    /** The KPIs from {@code from} to {@code to}, both included and not after today; without them, the last days. */
    @Transactional(readOnly = true)
    public BusinessKpisResponse kpis(LocalDate from, LocalDate to) {
        ZoneId zone = policy.timeZone();
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.minusDays(rules.defaultRangeDays() - 1L) : from;
        KpiRange range = KpiRange.of(start, end, rules.maxRangeDays());
        if (end.isAfter(today)) {
            throw new InvalidRequestException(IN_THE_FUTURE);
        }
        Instant rangeStart = range.start(zone);
        Instant rangeEnd = range.end(zone);

        Fleet fleet = records.fleet();
        long fleetBikes = fleet.shortUse().values().stream().mapToLong(Long::longValue).sum()
            + fleet.plan().values().stream().mapToLong(Long::longValue).sum();
        var rides = records.rides(rangeStart, rangeEnd);
        return new BusinessKpisResponse(range.from(), range.to(),
            BusinessKpis.utilization(range, zone, fleet, rides, records.plans(range.from(), range.to()), now),
            BusinessKpis.availability(range, zone, fleetBikes, records.openTickets(rangeStart, rangeEnd), now,
                rules.availabilityTargetPercent()),
            BusinessKpis.uses(range, zone, rides), records.activePlans(), records.waitingList(),
            BusinessKpis.repairs(records.closedTickets(rangeStart, rangeEnd)),
            BusinessKpis.fines(records.fines(rangeStart, rangeEnd)));
    }
}
