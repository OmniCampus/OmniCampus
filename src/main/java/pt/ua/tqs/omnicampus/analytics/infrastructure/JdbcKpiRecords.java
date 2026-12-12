package pt.ua.tqs.omnicampus.analytics.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.analytics.application.KpiRecords;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.FineRow;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.Fleet;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.PlanSpan;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.RideSpan;
import pt.ua.tqs.omnicampus.analytics.domain.BusinessKpis.TicketSpan;

/** The KPI records read with SQL (SCRUM-83): a read-only view over the tables of the other modules. */
@Repository
public class JdbcKpiRecords implements KpiRecords {

    private static final String TICKET_COLUMNS = "SELECT bike_id, opened_at, closed_at, deadline FROM maintenance_tickets ";

    private final JdbcTemplate jdbc;

    public JdbcKpiRecords(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Fleet fleet() {
        Map<String, Long> shortUse = new HashMap<>();
        Map<String, Long> plan = new HashMap<>();
        jdbc.query("SELECT type, bike_usage, count(*) AS bikes FROM bikes WHERE state <> 'RETIRED' GROUP BY type, bike_usage",
            (ResultSet rs) -> {
                Map<String, Long> target = "PLAN".equals(rs.getString("bike_usage")) ? plan : shortUse;
                target.put(rs.getString("type"), rs.getLong("bikes"));
            });
        return new Fleet(shortUse, plan);
    }

    @Override
    public List<RideSpan> rides(Instant start, Instant end) {
        return jdbc.query("""
            SELECT b.type, b.bike_usage, t.name, r.started_at, r.ended_at
            FROM rides r JOIN bikes b ON b.id = r.bike_id JOIN terminals t ON t.id = r.from_terminal_id
            WHERE r.started_at < ? AND (r.ended_at IS NULL OR r.ended_at > ?)""",
            (rs, row) -> new RideSpan(rs.getString("type"), rs.getString("bike_usage"), rs.getString("name"),
                instant(rs, "started_at"), instant(rs, "ended_at")),
            Timestamp.from(end), Timestamp.from(start));
    }

    @Override
    public List<PlanSpan> plans(LocalDate from, LocalDate to) {
        return jdbc.query("""
            SELECT b.type, p.start_date, p.end_date
            FROM rental_plans p JOIN bikes b ON b.id = p.bike_id
            WHERE p.status IN ('ACTIVE', 'CLOSED', 'NOT_RETURNED') AND p.start_date <= ? AND p.end_date >= ?""",
            (rs, row) -> new PlanSpan(rs.getString("type"), rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class)),
            to, from);
    }

    @Override
    public List<TicketSpan> openTickets(Instant start, Instant end) {
        return jdbc.query(TICKET_COLUMNS + "WHERE opened_at < ? AND (closed_at IS NULL OR closed_at > ?) "
                + "AND EXISTS (SELECT 1 FROM bikes b WHERE b.id = bike_id AND b.state <> 'RETIRED')",
            (rs, row) -> ticket(rs), Timestamp.from(end), Timestamp.from(start));
    }

    @Override
    public List<TicketSpan> closedTickets(Instant start, Instant end) {
        return jdbc.query(TICKET_COLUMNS + "WHERE closed_at >= ? AND closed_at < ?", (rs, row) -> ticket(rs),
            Timestamp.from(start), Timestamp.from(end));
    }

    @Override
    public List<FineRow> fines(Instant start, Instant end) {
        return jdbc.query("SELECT status, amount FROM fines WHERE created_at >= ? AND created_at < ?",
            (rs, row) -> new FineRow(rs.getString("status"), rs.getBigDecimal("amount")),
            Timestamp.from(start), Timestamp.from(end));
    }

    @Override
    public List<PlanCount> activePlans() {
        return jdbc.query("SELECT plan_type, count(*) AS plans FROM rental_plans WHERE status = 'ACTIVE' "
            + "GROUP BY plan_type ORDER BY plan_type", (rs, row) -> new PlanCount(rs.getString(1), rs.getLong(2)));
    }

    @Override
    public List<WaitingCount> waitingList() {
        return jdbc.query("SELECT plan_type, priority_tier, count(*) FROM waiting_list_requests WHERE status = 'WAITING' "
                + "GROUP BY plan_type, priority_tier ORDER BY plan_type, priority_tier",
            (rs, row) -> new WaitingCount(rs.getString(1), rs.getInt(2), rs.getLong(3)));
    }

    private static TicketSpan ticket(ResultSet rs) throws SQLException {
        return new TicketSpan(rs.getString("bike_id"), instant(rs, "opened_at"), instant(rs, "closed_at"),
            instant(rs, "deadline"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
