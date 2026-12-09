package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.FaultEvent;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.infrastructure.TicketRepository;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.TelemetryPort;

/** Fault events open maintenance tickets (SCRUM-82): severity by code (BR-29) and the bike leaving service (BR-26). */
class FaultTicketIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TelemetryPort telemetry;

    @Autowired
    private TicketRepository tickets;

    private ApiFixture api;

    @BeforeEach
    void setUp() {
        api = new ApiFixture(mvc, tokenProvider, jdbc, users);
    }

    /** Reports a fault of the bike through the telemetry port, as the simulator does over the events topic. */
    private TelemetryOutcome fault(String bikeId, String code) {
        String frame = jdbc.queryForObject("SELECT frame_number FROM bikes WHERE id = ?", String.class, bikeId);
        return telemetry.acceptFault(new FaultEvent(frame, Instant.now(), code));
    }

    @Test
    @DisplayName("A brake fault opens a HIGH ticket with its code, due 8 hours later, and the bike leaves service")
    void testFaultOpensHighTicket() throws Exception {
        String bike = api.availableBike();
        Instant before = Instant.now();

        assertThat(ticketCount(bike)).isZero();
        assertThat(fault(bike, "BRAKE")).isEqualTo(TelemetryOutcome.APPLIED);

        String json = ticketJson(bike);
        assertThat((Integer) JsonPath.read(json, "$.length()")).isEqualTo(1);
        assertThat((String) JsonPath.read(json, "$[0].faultCode")).isEqualTo("BRAKE");
        assertThat((String) JsonPath.read(json, "$[0].severity")).isEqualTo("HIGH");
        assertThat((String) JsonPath.read(json, "$[0].status")).isEqualTo("OPEN");
        Instant openedAt = Instant.parse(JsonPath.read(json, "$[0].openedAt"));
        assertThat(openedAt).isBetween(before.minusSeconds(1), Instant.now());
        assertThat(Instant.parse(JsonPath.read(json, "$[0].deadline")))
            .isEqualTo(openedAt.plus(Duration.ofHours(8)));
        assertThat(api.bikeState(bike)).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("Any other code opens a NORMAL ticket, due 48 hours later")
    void testOtherFaultOpensNormalTicket() throws Exception {
        String bike = api.availableBike();

        fault(bike, "MOTOR");

        String json = ticketJson(bike);
        assertThat((String) JsonPath.read(json, "$[0].severity")).isEqualTo("NORMAL");
        assertThat((String) JsonPath.read(json, "$[0].faultCode")).isEqualTo("MOTOR");
        Instant openedAt = Instant.parse(JsonPath.read(json, "$[0].openedAt"));
        assertThat(Instant.parse(JsonPath.read(json, "$[0].deadline")))
            .isEqualTo(openedAt.plus(Duration.ofHours(48)));
    }

    @Test
    @DisplayName("A repeated fault of a code with a ticket still open opens no second ticket (BR-29)")
    void testRepeatedFault() throws Exception {
        String bike = api.availableBike();

        fault(bike, "BRAKE");
        fault(bike, "BRAKE");

        assertThat(ticketCount(bike)).isEqualTo(1);
        assertThat(api.bikeState(bike)).isEqualTo("MAINTENANCE");
        assertThat(jdbc.queryForObject("SELECT open_tickets FROM bikes WHERE id = ?", Integer.class, bike))
            .isEqualTo(1);
    }

    @Test
    @DisplayName("Once the ticket of the code is closed, a new fault opens another one (BR-29)")
    void testFaultAfterClosing() throws Exception {
        String bike = api.availableBike();
        AppUser technician = api.user(Role.TECHNICIAN);
        fault(bike, "BRAKE");
        String ticket = (String) JsonPath.read(ticketJson(bike), "$[0].id");
        mvc.perform(patch("/api/tickets/" + ticket + "/assignee").header("Authorization", api.operator())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"technicianId\":\"%s\"}".formatted(technician.getId())))
            .andExpect(status().isOk());
        mvc.perform(patch("/api/tickets/" + ticket + "/close").header("Authorization", api.bearer(technician))
                .contentType(MediaType.APPLICATION_JSON).content("{\"resolution\":\"brake pads replaced\"}"))
            .andExpect(status().isOk());

        fault(bike, "BRAKE");

        assertThat(ticketCount(bike)).isEqualTo(2);
        assertThat((String) JsonPath.read(ticketJson(bike), "$[0].status")).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("A fault during a ride takes the bike out of service when the ride ends (BR-26)")
    void testFaultDuringRide() throws Exception {
        AppUser rider = api.endUser();
        String bike = api.availableBike();
        String ride = ApiFixture.id(api.startRide(rider, bike));

        fault(bike, "LOCK");
        assertThat(api.bikeState(bike)).isEqualTo("IN_USE");

        api.endRide(rider, ride, api.terminal(5)).andExpect(status().isOk());
        assertThat(api.bikeState(bike)).isEqualTo("MAINTENANCE");
    }

    @Test
    @DisplayName("A fault of a retired bike opens no ticket and does not stop the ingestion (BR-26)")
    void testRetiredBike() throws Exception {
        String bike = api.bike(api.terminal(5), "SHORT");
        jdbc.update("UPDATE bikes SET state = 'RETIRED', terminal_id = NULL WHERE id = ?", bike);

        assertThat(fault(bike, "BRAKE")).isEqualTo(TelemetryOutcome.APPLIED);

        assertThat(ticketCount(bike)).isZero();
    }

    @Test
    @DisplayName("A fault of an unknown bike opens no ticket (BR-32)")
    void testUnknownBike() {
        assertThat(telemetry.acceptFault(new FaultEvent(ApiFixture.unique("GHOST"), Instant.now(), "BRAKE")))
            .isEqualTo(TelemetryOutcome.UNKNOWN_BIKE);
    }

    @Test
    @DisplayName("Anonymous requests for the tickets of a bike get 401")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/tickets").param("bikeId", "b-1")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users and client managers do not read the tickets of a bike")
    @EnumSource(value = Role.class, names = {"END_USER", "CLIENT_MANAGER"})
    void testForbiddenRoles(Role role) throws Exception {
        mvc.perform(get("/api/tickets").param("bikeId", "b-1").header("Authorization", api.bearer(api.user(role))))
            .andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Operators, technicians and admins read the tickets of a bike, the latest first")
    @EnumSource(value = Role.class, names = {"OPERATOR", "TECHNICIAN", "ADMIN"})
    void testAllowedRoles(Role role) throws Exception {
        String bike = api.availableBike();
        fault(bike, "BRAKE");

        mvc.perform(get("/api/tickets").param("bikeId", bike).header("Authorization", api.bearer(api.user(role))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", Matchers.hasSize(1)))
            .andExpect(jsonPath("$[0].bikeId").value(bike))
            .andExpect(jsonPath("$[0].faultCode").value("BRAKE"));
    }

    @Test
    @DisplayName("The database refuses a second open ticket for the same bike and fault code (BR-29)")
    void testTheConstraintRefusesASecondOpenTicket() throws Exception {
        String bike = api.availableBike();
        tickets.saveAndFlush(faultTicket(bike, "BRAKE"));

        assertThatThrownBy(() -> tickets.saveAndFlush(faultTicket(bike, "BRAKE")))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("uq_tickets_open_fault");
    }

    @Test
    @DisplayName("A closed ticket of the code does not stop a new open one (BR-29)")
    void testTheConstraintIgnoresAClosedTicket() throws Exception {
        String bike = api.availableBike();
        AppUser technician = api.user(Role.TECHNICIAN);
        MaintenanceTicket closed = faultTicket(bike, "BRAKE");
        closed.assignTo(technician.getId());
        closed.close(technician.getId(), "brake pads replaced", Instant.now());
        tickets.saveAndFlush(closed);

        tickets.saveAndFlush(faultTicket(bike, "BRAKE"));

        assertThat(ticketCount(bike)).isEqualTo(2);
    }

    private MaintenanceTicket faultTicket(String bikeId, String code) {
        return MaintenanceTicket.forFault(UUID.randomUUID().toString(), bikeId, TicketSeverity.HIGH, code,
            Instant.now(), Duration.ofHours(8));
    }

    private String ticketJson(String bikeId) throws Exception {
        return mvc.perform(get("/api/tickets").param("bikeId", bikeId).header("Authorization", api.operator()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    private int ticketCount(String bikeId) {
        return jdbc.queryForObject("SELECT count(*) FROM maintenance_tickets WHERE bike_id = ?", Integer.class, bikeId);
    }
}
