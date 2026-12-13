package pt.ua.tqs.omnicampus.fleet.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.BikeRow;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.TerminalRow;

/** What the fleet dashboard reads (SCRUM-73), as it is now. */
public interface FleetRecords {

    /** The terminals, by name. */
    List<TerminalRow> terminals();

    /** Every bike of the fleet, retired ones included. */
    List<BikeRow> bikes();

    /** The maintenance tickets not closed, the nearest SLA deadline first. */
    List<OpenTicket> openTickets();

    /** The plans flagged NOT_RETURNED (BR-30), the oldest end date first. */
    List<NotReturnedPlan> notReturnedPlans();

    record OpenTicket(String id, String bikeId, String frameNumber, String severity, String status, Instant deadline) {
    }

    record NotReturnedPlan(String id, String bikeId, String frameNumber, String userId, String planType,
                           LocalDate endDate) {
    }
}
