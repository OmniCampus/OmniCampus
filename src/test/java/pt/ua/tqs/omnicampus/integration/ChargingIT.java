package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.DockCharging;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.TelemetryPort;

/** Docks flagged as not charging (SCRUM-49, BR-10): the readings go through the telemetry port. */
class ChargingIT extends AbstractOmniCampusIT {

    private static final String NOT_CHARGING = "/api/operator/not-charging-docks";
    private static final Duration WINDOW = Duration.ofMinutes(60);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private TelemetryPort telemetry;

    @Autowired
    private TerminalRepository terminals;

    @Autowired
    private BikeRepository bikes;

    private final Instant now = Instant.now();

    private String bearer(Role role) {
        return "Bearer " + tokenProvider.generateToken(role.name().toLowerCase() + "@uvs.example", role);
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private Terminal terminal() {
        return terminals.saveAndFlush(new Terminal(UUID.randomUUID().toString(), unique("T"), 12, 40.63, -8.65));
    }

    private Bike bike(Terminal terminal) {
        return bikes.saveAndFlush(Bike.register(UUID.randomUUID().toString(), unique("CH"), BikeType.E_BIKE,
            BikeUsage.SHORT, terminal));
    }

    /** A reading through the port, docked at the terminal, or away from any when it is null. */
    private void read(Bike bike, Terminal terminal, int battery, Duration ago) {
        TelemetryOutcome outcome = telemetry.accept(new TelemetryReading(bike.getFrameNumber(), now.minus(ago), battery,
            terminal != null, 40.63, -8.65, terminal == null ? null : terminal.getId(), terminal != null));
        assertThat(outcome).isEqualTo(TelemetryOutcome.APPLIED);
    }

    private List<String> flaggedBikes(Role role) throws Exception {
        String json = mvc.perform(get(NOT_CHARGING).header("Authorization", bearer(role)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$[*].bikeId");
    }

    @Test
    @DisplayName("Anonymous requests for the docks not charging get 401")
    void testAnonymous() throws Exception {
        mvc.perform(get(NOT_CHARGING)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("End users and client managers cannot see the docks not charging")
    @EnumSource(value = Role.class, names = {"END_USER", "CLIENT_MANAGER"})
    void testForbiddenRoles(Role role) throws Exception {
        mvc.perform(get(NOT_CHARGING).header("Authorization", bearer(role))).andExpect(status().isForbidden());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Operators, technicians and admins see a dock whose bike's battery has not risen for 60 minutes")
    @EnumSource(value = Role.class, names = {"OPERATOR", "TECHNICIAN", "ADMIN"})
    void testAllowedRoles(Role role) throws Exception {
        Terminal library = terminal();
        Bike flat = bike(library);
        read(flat, library, 50, Duration.ofMinutes(61));
        read(flat, library, 50, Duration.ofMinutes(1));

        assertThat(flaggedBikes(role)).contains(flat.getId());
    }

    @Test
    @DisplayName("Only docks below 100 % without a rise for 60 minutes are flagged, as the domain rule says (BR-10)")
    void testOnlyFlatDocksAreFlagged() throws Exception {
        Terminal library = terminal();
        Bike flat = bike(library);
        read(flat, library, 50, Duration.ofMinutes(61));
        read(flat, library, 48, Duration.ofMinutes(1));
        Bike charging = bike(library);
        read(charging, library, 50, Duration.ofMinutes(61));
        read(charging, library, 60, Duration.ofMinutes(1));
        Bike full = bike(library);
        read(full, library, 100, Duration.ofMinutes(61));
        read(full, library, 100, Duration.ofMinutes(1));
        Bike away = bike(library);
        read(away, library, 50, Duration.ofMinutes(61));
        read(away, null, 50, Duration.ofMinutes(1));
        Bike justDocked = bike(library);
        read(justDocked, null, 50, Duration.ofMinutes(61));
        read(justDocked, library, 50, Duration.ofMinutes(59));
        Set<String> mine = Set.of(flat.getId(), charging.getId(), full.getId(), away.getId(), justDocked.getId());

        List<String> flagged = flaggedBikes(Role.OPERATOR).stream().filter(mine::contains).toList();
        Set<String> byDomainRule = bikes.findAllById(mine).stream()
            .filter(b -> DockCharging.isNotCharging(b.getTerminal() != null, b.getBatteryPct(), b.getBatteryRoseAt(),
                now, WINDOW))
            .map(Bike::getId)
            .collect(Collectors.toSet());

        assertThat(flagged).containsExactly(flat.getId());
        assertThat(byDomainRule).containsExactly(flat.getId());
    }
}
