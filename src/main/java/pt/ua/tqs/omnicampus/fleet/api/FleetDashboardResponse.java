package pt.ua.tqs.omnicampus.fleet.api;

import java.time.Instant;
import java.util.List;

import pt.ua.tqs.omnicampus.fleet.application.FleetRecords.NotReturnedPlan;
import pt.ua.tqs.omnicampus.fleet.application.FleetRecords.OpenTicket;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.BikeRow;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.StateCount;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.TerminalStatus;

/**
 * The fleet dashboard (SCRUM-73), computed when it is requested: {@code generatedAt} says how old the data is.
 *
 * @param fleet the bikes per pool and lifecycle state
 * @param terminals per terminal: whether it is active, docked bikes per pool and state, occupancy and docks not charging (BR-10)
 * @param belowReservationThreshold short-use bikes whose battery is below the threshold of BR-04
 * @param staleTelemetry bikes with no telemetry for longer than the limit of BR-04
 * @param openTickets maintenance tickets not closed, the nearest SLA deadline first
 * @param notReturnedPlans plans flagged NOT_RETURNED (BR-30)
 */
public record FleetDashboardResponse(Instant generatedAt, int batteryThreshold, List<StateCount> fleet,
                                     List<TerminalStatus> terminals, List<BikeRow> belowReservationThreshold,
                                     List<BikeRow> staleTelemetry, List<OpenTicket> openTickets,
                                     List<NotReturnedPlan> notReturnedPlans) {
}
