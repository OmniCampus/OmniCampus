package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/**
 * SCRUM-83, BR-34: the business KPIs read from what the platform recorded. The database is shared, so each test works
 * on a day of its own in 2027, or compares the figures before and after what it adds.
 */
@Import(TestClockConfig.class)
class BusinessKpiIT extends AbstractOmniCampusIT {

    private static final String KPIS = "/api/kpis/business";
    private static final ZoneId CAMPUS = ZoneId.of("Europe/Lisbon");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    private ApiFixture api;
    private String manager;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
        manager = api.bearer(api.user(Role.CLIENT_MANAGER));
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private static Instant at(LocalDate day, int hour) {
        return day.atTime(LocalTime.of(hour, 0)).atZone(CAMPUS).toInstant();
    }

    private String kpis(LocalDate from, LocalDate to) throws Exception {
        return mvc.perform(get(KPIS).param("from", from.toString()).param("to", to.toString())
                .header("Authorization", manager))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** The operator opens a HIGH ticket for the bike at {@code opened} and a technician closes it at {@code closed}. */
    private void repaired(String bike, Instant opened, Instant closed) throws Exception {
        clock.set(opened);
        String ticket = ApiFixture.id(mvc.perform(post("/api/tickets").header("Authorization", api.operator())
            .contentType(MediaType.APPLICATION_JSON).content("{\"bikeId\":\"%s\",\"severity\":\"HIGH\"}".formatted(bike))));
        AppUser technician = api.user(Role.TECHNICIAN);
        mvc.perform(patch("/api/tickets/" + ticket + "/assignee").header("Authorization", api.operator())
                .contentType(MediaType.APPLICATION_JSON).content("{\"technicianId\":\"%s\"}".formatted(technician.getId())))
            .andExpect(status().isOk());
        clock.set(closed);
        mvc.perform(patch("/api/tickets/" + ticket + "/close").header("Authorization", api.bearer(technician))
                .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"fixed\"}"))
            .andExpect(status().isOk());
    }

    /** A ride of a new end user on the bike from {@code start} to {@code end}, with the business clock moved. */
    private void ride(String bike, String terminal, Instant start, Instant end) throws Exception {
        clock.set(start);
        jdbc.update("UPDATE bikes SET last_telemetry_at = ? WHERE id = ?", Timestamp.from(start), bike);
        AppUser rider = api.endUser();
        String ride = ApiFixture.id(api.startRide(rider, bike));
        clock.set(end);
        api.endRide(rider, ride, terminal).andExpect(status().isOk());
    }

    /** The number at the path; a filter that matches nothing reads as zero. */
    private static BigDecimal number(String body, String path) {
        Object value = JsonPath.read(body, path);
        if (value instanceof List<?> values) {
            return values.isEmpty() ? BigDecimal.ZERO : new BigDecimal(values.getFirst().toString());
        }
        return new BigDecimal(value.toString());
    }

    @Test
    @DisplayName("Repairs of the range: mean and 90th percentile of the time to repair, and the share within the SLA")
    void testRepairs() throws Exception {
        LocalDate day = LocalDate.of(2027, 6, 3);
        String terminal = api.terminal(5);
        repaired(api.bike(terminal, "SHORT"), at(day, 8), at(day, 10));
        repaired(api.bike(terminal, "SHORT"), at(day, 8), at(day, 17));

        mvc.perform(get(KPIS).param("from", day.toString()).param("to", day.toString()).header("Authorization", manager))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.repairs.closed").value(2)).andExpect(jsonPath("$.repairs.meanMinutes").value(330))
            .andExpect(jsonPath("$.repairs.p90Minutes").value(540))
            .andExpect(jsonPath("$.repairs.withinSlaPercent").value(50.0));
    }

    @Test
    @DisplayName("Fines issued in the range, with their amount, and how many are paid")
    void testFines() throws Exception {
        LocalDate day = LocalDate.of(2027, 6, 4);
        AppUser user = api.endUser();
        for (String[] fine : new String[][] {{"PAID", "0.50"}, {"UNPAID", "2.00"}}) {
            jdbc.update("INSERT INTO fines (id, user_id, type, amount, reason, status, created_at) "
                    + "VALUES (?, ?, 'OVERTIME', ?, 'seeded for the KPIs', ?, ?)", UUID.randomUUID().toString(),
                user.getId(), new BigDecimal(fine[1]), fine[0], Timestamp.from(at(day, 9)));
        }

        clock.set(at(day.plusDays(1), 12));

        String body = kpis(day, day);

        assertThat((int) JsonPath.read(body, "$.fines.issued")).isEqualTo(2);
        assertThat(new BigDecimal(JsonPath.read(body, "$.fines.issuedAmount").toString())).isEqualByComparingTo("2.50");
        assertThat((int) JsonPath.read(body, "$.fines.paid")).isEqualTo(1);
    }

    @Test
    @DisplayName("Rides add their hours to the utilization of their bike type and count as uses of their terminal")
    void testUtilizationAndUses() throws Exception {
        LocalDate day = LocalDate.of(2027, 6, 2);
        String terminal = api.terminal(5);
        String name = JsonPath.read(mvc.perform(get("/api/terminals/" + terminal).header("Authorization", api.operator()))
            .andReturn().getResponse().getContentAsString(), "$.name");
        String first = api.availableBike(terminal);
        String second = api.availableBike(terminal);
        Instant now = at(day.plusDays(1), 12);
        clock.set(now);
        String hoursPath = "$.utilization[?(@.date == '" + day + "' && @.bikeType == 'E_BIKE')].shortUseInUseHours";
        BigDecimal before = number(kpis(day, day), hoursPath);

        ride(first, terminal, at(day, 8), at(day, 11));
        ride(second, terminal, at(day, 14), at(day, 17));
        clock.set(now);
        String after = kpis(day, day);

        assertThat(number(after, hoursPath).subtract(before)).isEqualByComparingTo("6.00");
        List<Integer> uses = JsonPath.read(after, "$.usesPerDay[?(@.terminal == '" + name + "')].rides");
        assertThat(uses).containsExactly(2);
    }

    @Test
    @DisplayName("A ticket adds its hours to the maintenance time of the day; availability is checked against 90 %")
    void testAvailability() throws Exception {
        LocalDate day = LocalDate.of(2027, 6, 5);
        String bike = api.bike(api.terminal(5), "SHORT");
        Instant now = at(day.plusDays(1), 12);
        clock.set(now);
        String hoursPath = "$.availability.days[0].maintenanceHours";
        BigDecimal before = number(kpis(day, day), hoursPath);

        repaired(bike, at(day, 10), at(day, 16));
        clock.set(now);
        String after = kpis(day, day);

        assertThat(number(after, hoursPath).subtract(before)).isEqualByComparingTo("6.00");
        assertThat((int) JsonPath.read(after, "$.availability.targetPercent")).isEqualTo(90);
        BigDecimal overall = new BigDecimal(JsonPath.read(after, "$.availability.overallPercent").toString());
        boolean met = JsonPath.read(after, "$.availability.met");
        assertThat(met).isEqualTo(overall.compareTo(BigDecimal.valueOf(90)) >= 0);
    }

    @Test
    @DisplayName("A waiting request counts in the waiting list of its plan type and tier")
    void testWaitingList() throws Exception {
        LocalDate today = LocalDate.now(CAMPUS);
        String path = "$.waitingListNow[?(@.planType == 'YEAR' && @.tier == 2)].requests";
        BigDecimal before = number(kpis(today, today), path);
        String request = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO waiting_list_requests (id, user_id, plan_type, bike_type, status, requested_at, "
            + "priority_tier) VALUES (?, ?, 'YEAR', 'ADAPTED_BIKE', 'WAITING', now(), 2)", request, api.endUser().getId());
        try {
            assertThat(number(kpis(today, today), path).subtract(before)).isEqualByComparingTo("1");
        } finally {
            // Other tests offer plan bikes to the waiting list: this request must not stay in it.
            jdbc.update("UPDATE waiting_list_requests SET status = 'WITHDRAWN' WHERE id = ?", request);
        }
    }

    @Test
    @DisplayName("Without a range the KPIs cover the last 7 days, today included")
    void testDefaultRange() throws Exception {
        clock.set(at(LocalDate.of(2027, 6, 10), 12));

        mvc.perform(get(KPIS).header("Authorization", manager)).andExpect(status().isOk())
            .andExpect(jsonPath("$.from").value("2027-06-04")).andExpect(jsonPath("$.to").value("2027-06-10"));
    }

    @Test
    @DisplayName("A range ending before it starts, or longer than 92 days, is 400; 92 days are allowed")
    void testRange() throws Exception {
        clock.set(at(LocalDate.of(2027, 6, 10), 12));
        mvc.perform(get(KPIS).param("from", "2027-06-10").param("to", "2027-06-09").header("Authorization", manager))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("the range must start on or before its end"));
        mvc.perform(get(KPIS).param("from", "2027-03-09").param("to", "2027-06-09").header("Authorization", manager))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("the range must be at most 92 days"));
        mvc.perform(get(KPIS).param("from", "2027-03-10").param("to", "2027-06-09").header("Authorization", manager))
            .andExpect(status().isOk());
        mvc.perform(get(KPIS).param("from", "yesterday").header("Authorization", manager))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A range ending today is allowed; one ending tomorrow is 400, as its days have not happened")
    void testFutureRange() throws Exception {
        LocalDate today = LocalDate.of(2027, 6, 10);
        clock.set(at(today, 12));

        mvc.perform(get(KPIS).param("from", "2027-06-10").param("to", "2027-06-10").header("Authorization", manager))
            .andExpect(status().isOk());
        mvc.perform(get(KPIS).param("from", "2027-06-10").param("to", "2027-06-11").header("Authorization", manager))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("the range must not end in the future"));
    }

    @Test
    @DisplayName("The open ticket of a bike that was retired adds no maintenance time: the bike is not in the fleet")
    void testTicketOfRetiredBike() throws Exception {
        LocalDate day = LocalDate.of(2027, 6, 7);
        String bike = api.bike(api.terminal(5), "SHORT");
        clock.set(at(day, 10));
        mvc.perform(post("/api/tickets").header("Authorization", api.operator()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"bikeId\":\"%s\",\"severity\":\"HIGH\"}".formatted(bike))).andExpect(status().isCreated());
        clock.set(at(day.plusDays(1), 12));
        String hoursPath = "$.availability.days[0].maintenanceHours";
        BigDecimal inTheFleet = number(kpis(day, day), hoursPath);

        mvc.perform(patch("/api/bikes/" + bike + "/retire").header("Authorization", api.operator())).andExpect(status().isOk());

        // Open from 10:00 to the end of the day: those 14 hours leave with the bike.
        assertThat(inTheFleet.subtract(number(kpis(day, day), hoursPath))).isEqualByComparingTo("14.00");
    }

    @Test
    @DisplayName("Reading the KPIs without a token is 401")
    void testAnonymous() throws Exception {
        mvc.perform(get(KPIS)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("The KPIs are for the client backoffice: end users, operators and technicians get 403")
    @EnumSource(value = Role.class, names = {"END_USER", "OPERATOR", "TECHNICIAN"})
    void testForbidden(Role role) throws Exception {
        mvc.perform(get(KPIS).header("Authorization", api.bearer(api.user(role)))).andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Client managers and admins read the KPIs")
    @EnumSource(value = Role.class, names = {"CLIENT_MANAGER", "ADMIN"})
    void testAllowed(Role role) throws Exception {
        mvc.perform(get(KPIS).header("Authorization", api.bearer(api.user(role)))).andExpect(status().isOk());
    }
}
