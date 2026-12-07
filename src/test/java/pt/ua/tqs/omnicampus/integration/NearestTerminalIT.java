package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/**
 * The nearest terminals (SCRUM-44) through the API, against PostgreSQL. The database is shared by the whole run, so
 * each test puts its terminals around a random point far from the campus and from the other tests.
 */
class NearestTerminalIT extends AbstractOmniCampusIT {

    private static final double METER = 1 / 111_195.0;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private JdbcTemplate jdbc;

    private double latitude;
    private double longitude;
    private String library;
    private String canteen;
    private String rectory;

    private String bearer(Role role) {
        return "Bearer " + tokenProvider.generateToken(role.name().toLowerCase() + "@uvs.example", role);
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String terminal(String name, double metersNorth, int docks) throws Exception {
        return JsonPath.read(mvc.perform(post("/api/terminals").header("Authorization", bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"docks\":%d,\"latitude\":%s,\"longitude\":%s}"
                    .formatted(unique(name), docks, latitude + metersNorth * METER, longitude)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    /** Docks a bike of this type at the terminal, AVAILABLE with fresh telemetry and a charged battery. */
    private void availableBike(String terminal, String type) throws Exception {
        String bike = JsonPath.read(mvc.perform(post("/api/bikes").header("Authorization", bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"frameNumber\":\"%s\",\"type\":\"%s\",\"usage\":\"SHORT\",\"terminalId\":\"%s\"}"
                    .formatted(unique("NEAR"), type, terminal)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        jdbc.update("UPDATE bikes SET state = 'AVAILABLE', last_telemetry_at = now(), battery_pct = 80 WHERE id = ?", bike);
    }

    /** Canteen 100 m away, empty and full; Library 300 m, with an e-bike and free docks; Rectory 600 m, empty. */
    @BeforeEach
    void campus() throws Exception {
        latitude = ThreadLocalRandom.current().nextDouble(-50, -10);
        longitude = ThreadLocalRandom.current().nextDouble(-170, 170);
        canteen = terminal("Canteen", 100, 1);
        availableBike(canteen, "CARGO_BIKE");
        library = terminal("Library", 300, 10);
        availableBike(library, "E_BIKE");
        rectory = terminal("Rectory", 600, 10);
    }

    private ResultActions nearest(String query) throws Exception {
        return mvc.perform(get("/api/terminals/nearest?" + query).header("Authorization", bearer(Role.END_USER)));
    }

    private ResultActions nearMe(String extra) throws Exception {
        return nearest("latitude=%s&longitude=%s%s".formatted(latitude, longitude, extra));
    }

    /** The ids of the first three terminals listed: this test's own, being the nearest. */
    private static List<String> firstIds(ResultActions result) throws Exception {
        List<String> ids = JsonPath.read(result.andExpect(status().isOk()).andReturn().getResponse()
            .getContentAsString(), "$[*].id");
        return ids.subList(0, Math.min(3, ids.size()));
    }

    @Test
    @DisplayName("From my location, the terminals are ordered by distance, with the distance in meters")
    void testOrderedByDistance() throws Exception {
        assertThat(firstIds(nearMe(""))).containsExactly(canteen, library, rectory);
        nearMe("").andExpect(jsonPath("$[0].distanceMeters").value(100))
            .andExpect(jsonPath("$[1].distanceMeters").value(300))
            .andExpect(jsonPath("$[1].availableBikes").value(1))
            .andExpect(jsonPath("$[0].freeDocks").value(0));
    }

    @Test
    @DisplayName("The nearest terminal with an available bike of a type skips terminals without one (BR-04)")
    void testNearestWithBikeOfType() throws Exception {
        assertThat(firstIds(nearMe("&need=BIKE&type=E_BIKE")).getFirst()).isEqualTo(library);
        assertThat(firstIds(nearMe("&need=BIKE&type=CARGO_BIKE")).getFirst()).isEqualTo(canteen);
        assertThat(firstIds(nearMe("&need=BIKE"))).startsWith(canteen, library).doesNotContain(rectory);
    }

    @Test
    @DisplayName("The nearest terminal with a free dock skips full terminals (BR-05)")
    void testNearestWithFreeDock() throws Exception {
        assertThat(firstIds(nearMe("&need=DOCK"))).startsWith(library, rectory).doesNotContain(canteen);
    }

    @Test
    @DisplayName("Without a location, the user chooses the starting terminal, listed first at 0 m")
    void testFromATerminal() throws Exception {
        assertThat(firstIds(nearest("from=" + rectory))).containsExactly(rectory, library, canteen);
        nearest("from=" + rectory).andExpect(jsonPath("$[0].distanceMeters").value(0));
    }

    @Test
    @DisplayName("Deactivated terminals are not offered")
    void testInactiveHidden() throws Exception {
        mvc.perform(patch("/api/terminals/" + rectory + "/deactivate").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isOk());

        assertThat(firstIds(nearMe(""))).containsSubsequence(canteen, library).doesNotContain(rectory);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Every signed-in role may look for the nearest terminals")
    @EnumSource(Role.class)
    void testEveryRole(Role role) throws Exception {
        mvc.perform(get("/api/terminals/nearest?from=" + library).header("Authorization", bearer(role)))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Without a token the nearest terminals are 401")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/terminals/nearest?from=" + library)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Without a location or a starting terminal, or with half a location, the request is 400")
    void testNoStartingPoint() throws Exception {
        for (String query : List.of("", "latitude=40.63", "longitude=-8.65", "need=DOCK")) {
            nearest(query)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("location or starting terminal required"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("A location outside the globe, or not a number, is 400")
    @ValueSource(strings = {"latitude=91&longitude=0", "latitude=0&longitude=181", "latitude=-90.0001&longitude=0",
        "latitude=NaN&longitude=0", "latitude=0&longitude=NaN", "latitude=Infinity&longitude=0",
        "latitude=0&longitude=-Infinity"})
    void testInvalidLocation(String query) throws Exception {
        nearest(query)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("The edges of the globe are valid locations")
    void testEdgesOfTheGlobe() throws Exception {
        nearest("latitude=90&longitude=180").andExpect(status().isOk());
        nearest("latitude=-90&longitude=-180").andExpect(status().isOk());
    }

    @Test
    @DisplayName("A deactivated starting terminal is refused with 409")
    void testInactiveStart() throws Exception {
        mvc.perform(patch("/api/terminals/" + rectory + "/deactivate").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isOk());

        nearest("from=" + rectory)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("terminal is not active"));
    }

    @Test
    @DisplayName("A bike type alone looks for a bike of that type (BR-04)")
    void testTypeLooksForABike() throws Exception {
        assertThat(firstIds(nearMe("&type=E_BIKE"))).startsWith(library).doesNotContain(canteen, rectory);
    }

    @Test
    @DisplayName("A bike type with a free dock is 400: the type applies only to bikes")
    void testTypeWithDock() throws Exception {
        nearMe("&type=E_BIKE&need=DOCK")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("a bike type applies only when looking for a bike"));
    }

    @Test
    @DisplayName("An unknown starting terminal is 404")
    void testUnknownStart() throws Exception {
        nearest("from=no-such-terminal")
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("terminal not found"));
    }
}
