package pt.ua.tqs.omnicampus.fleet.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.fleet.api.FleetDashboardResponse;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.BikeRow;
import pt.ua.tqs.omnicampus.service.AvailabilityRules;
import pt.ua.tqs.omnicampus.service.ChargingRules;

/**
 * The fleet dashboard of the operator (SCRUM-73). It is computed on every request from the stored state, so the data
 * is as old as the last telemetry stored, never older than the request.
 */
@Service
public class FleetDashboardService {

    private final FleetRecords records;
    private final AvailabilityRules availability;
    private final ChargingRules charging;
    private final Clock clock;

    public FleetDashboardService(FleetRecords records, AvailabilityRules availability, ChargingRules charging,
                                 Clock clock) {
        this.records = records;
        this.availability = availability;
        this.charging = charging;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public FleetDashboardResponse dashboard() {
        Instant now = clock.instant();
        AvailabilityCriteria criteria = availability.at(now);
        List<BikeRow> bikes = records.bikes();
        return new FleetDashboardResponse(now, criteria.batteryThreshold(), FleetDashboard.states(bikes),
            FleetDashboard.terminals(records.terminals(), bikes, now, charging.notChargingAfter()),
            FleetDashboard.belowThreshold(bikes, criteria), FleetDashboard.staleTelemetry(bikes, criteria),
            records.openTickets(), records.notReturnedPlans());
    }
}
