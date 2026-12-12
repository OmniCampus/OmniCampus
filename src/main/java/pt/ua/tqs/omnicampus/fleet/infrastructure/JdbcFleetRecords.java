package pt.ua.tqs.omnicampus.fleet.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.fleet.application.FleetRecords;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.BikeRow;
import pt.ua.tqs.omnicampus.fleet.domain.FleetDashboard.TerminalRow;

/** The fleet dashboard read with SQL (SCRUM-73): one query per list, without loading the entities. */
@Repository
public class JdbcFleetRecords implements FleetRecords {

    private final JdbcTemplate jdbc;

    public JdbcFleetRecords(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<TerminalRow> terminals() {
        return jdbc.query("SELECT id, name, docks, active FROM terminals ORDER BY name, id",
            (rs, row) -> new TerminalRow(rs.getString("id"), rs.getString("name"), rs.getInt("docks"),
                rs.getBoolean("active")));
    }

    @Override
    public List<BikeRow> bikes() {
        return jdbc.query("SELECT id, frame_number, bike_usage, state, terminal_id, battery_pct, last_telemetry_at, "
                + "battery_rose_at FROM bikes",
            (rs, row) -> new BikeRow(rs.getString("id"), rs.getString("frame_number"),
                BikeUsage.valueOf(rs.getString("bike_usage")), BikeState.valueOf(rs.getString("state")),
                rs.getString("terminal_id"), rs.getObject("battery_pct", Integer.class), instant(rs, "last_telemetry_at"),
                instant(rs, "battery_rose_at")));
    }

    @Override
    public List<OpenTicket> openTickets() {
        return jdbc.query("""
            SELECT t.id, t.bike_id, b.frame_number, t.severity, t.status, t.deadline
            FROM maintenance_tickets t JOIN bikes b ON b.id = t.bike_id
            WHERE t.status <> 'CLOSED' ORDER BY t.deadline, t.id""",
            (rs, row) -> new OpenTicket(rs.getString("id"), rs.getString("bike_id"), rs.getString("frame_number"),
                rs.getString("severity"), rs.getString("status"), instant(rs, "deadline")));
    }

    @Override
    public List<NotReturnedPlan> notReturnedPlans() {
        return jdbc.query("""
            SELECT p.id, p.bike_id, b.frame_number, p.user_id, p.plan_type, p.end_date
            FROM rental_plans p JOIN bikes b ON b.id = p.bike_id
            WHERE p.status = 'NOT_RETURNED' ORDER BY p.end_date, p.id""",
            (rs, row) -> new NotReturnedPlan(rs.getString("id"), rs.getString("bike_id"), rs.getString("frame_number"),
                rs.getString("user_id"), rs.getString("plan_type"), rs.getObject("end_date", LocalDate.class)));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
