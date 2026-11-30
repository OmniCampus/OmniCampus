package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.dto.BikeRequest;
import pt.ua.tqs.omnicampus.repository.BikeRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;
import pt.ua.tqs.omnicampus.service.BikeService;

class BikeIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private BikeService bikeService;

    @Autowired
    private BikeRepository bikeRepository;

    @Autowired
    private TerminalRepository terminalRepository;

    /** The database is shared by the whole run, so names and frame numbers are unique per test. */
    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String bearer(Role role) {
        return "Bearer " + tokenProvider.generateToken(role.name().toLowerCase() + "@uvs.example", role);
    }

    private String terminal(int docks) throws Exception {
        String body = """
            {"name":"%s","docks":%d,"latitude":40.63,"longitude":-8.65}""".formatted(unique("Terminal"), docks);
        String json = mvc.perform(post("/api/terminals").header("Authorization", bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private ResultActions register(Role role, String body) throws Exception {
        return mvc.perform(post("/api/bikes").header("Authorization", bearer(role))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions register(Role role, String frame, String terminalId) throws Exception {
        return register(role, """
            {"frameNumber":"%s","type":"E_BIKE","usage":"SHORT","terminalId":"%s"}""".formatted(frame, terminalId));
    }

    @Test
    @DisplayName("A registered bike is in MAINTENANCE, can be read back and takes a dock")
    void testRegisterBike() throws Exception {
        String terminalId = terminal(12);
        String frame = unique("UVS");

        String json = register(Role.OPERATOR, frame, terminalId)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.frameNumber").value(frame))
            .andExpect(jsonPath("$.type").value("E_BIKE"))
            .andExpect(jsonPath("$.usage").value("SHORT"))
            .andExpect(jsonPath("$.state").value("MAINTENANCE"))
            .andExpect(jsonPath("$.terminalId").value(terminalId))
            .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.id");

        mvc.perform(get("/api/bikes/" + id).header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("MAINTENANCE"));
        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(jsonPath("$[?(@.id=='" + terminalId + "')].freeDocks").value(hasItem(11)));
    }

    @Test
    @DisplayName("A frame number already registered, in another case, is rejected")
    void testDuplicateFrameNumber() throws Exception {
        String terminalId = terminal(12);
        String frame = unique("UVS");
        register(Role.OPERATOR, frame, terminalId).andExpect(status().isCreated());

        register(Role.OPERATOR, frame.toLowerCase(), terminalId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("frame number already in use"));
    }

    @Test
    @DisplayName("A bike cannot be registered at a full terminal")
    void testTerminalFull() throws Exception {
        String terminalId = terminal(1);
        register(Role.OPERATOR, unique("UVS"), terminalId).andExpect(status().isCreated());

        register(Role.OPERATOR, unique("UVS"), terminalId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("terminal is full"));
    }

    @Test
    @DisplayName("A bike cannot be registered at an inactive terminal")
    void testInactiveTerminal() throws Exception {
        String terminalId = terminal(5);
        mvc.perform(patch("/api/terminals/" + terminalId + "/deactivate").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isOk());

        register(Role.OPERATOR, unique("UVS"), terminalId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("terminal is not active"));
    }

    @Test
    @DisplayName("A bike at an unknown terminal is not found")
    void testUnknownTerminal() throws Exception {
        register(Role.OPERATOR, unique("UVS"), "nope")
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("terminal not found"));
    }

    @Test
    @DisplayName("Reading an unknown bike is not found")
    void testUnknownBike() throws Exception {
        mvc.perform(get("/api/bikes/nope").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @ParameterizedTest
    @DisplayName("Invalid bike data is rejected with a validation error")
    @ValueSource(strings = {
        "{\"frameNumber\":\" \",\"type\":\"E_BIKE\",\"usage\":\"SHORT\",\"terminalId\":\"t\"}",
        "{\"frameNumber\":\"UVS-1\",\"usage\":\"SHORT\",\"terminalId\":\"t\"}",
        "{\"frameNumber\":\"UVS-1\",\"type\":\"E_BIKE\",\"terminalId\":\"t\"}",
        "{\"frameNumber\":\"UVS-1\",\"type\":\"E_BIKE\",\"usage\":\"SHORT\"}",
        "{\"frameNumber\":\"UVS-1\",\"type\":\"SCOOTER\",\"usage\":\"SHORT\",\"terminalId\":\"t\"}",
        "{\"frameNumber\":\"UVS-1\",\"type\":\"E_BIKE\",\"usage\":\"FOREVER\",\"terminalId\":\"t\"}"
    })
    void testInvalidBike(String body) throws Exception {
        register(Role.OPERATOR, body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("A frame number longer than 64 characters is rejected with a validation error")
    void testFrameNumberTooLong() throws Exception {
        register(Role.OPERATOR, "X".repeat(65), terminal(5)).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A frame number that grows past 64 characters when upper-cased is rejected, not a 500")
    void testFrameNumberThatGrowsWhenNormalised() throws Exception {
        // 'ß' upper-cases to 'SS': 63 characters plus 'ß' would become 65 and overflow the column.
        register(Role.OPERATOR, "X".repeat(63) + "ß", terminal(5)).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A 64-character frame number with surrounding spaces is accepted and stored trimmed")
    void testFrameNumberWithSurroundingSpaces() throws Exception {
        String frame = unique("UVS") + "X".repeat(64 - 12);
        register(Role.OPERATOR, "  " + frame.toLowerCase() + " ", terminal(5))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.frameNumber").value(frame));
    }

    @Test
    @DisplayName("An admin may register a bike")
    void testAdminMayRegister() throws Exception {
        register(Role.ADMIN, unique("UVS"), terminal(5)).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @DisplayName("Only operators and admins may register or read bikes")
    @EnumSource(value = Role.class, names = {"END_USER", "TECHNICIAN", "CLIENT_MANAGER"})
    void testOtherRolesForbidden(Role role) throws Exception {
        register(role, unique("UVS"), terminal(5)).andExpect(status().isForbidden());
        mvc.perform(get("/api/bikes/any").header("Authorization", bearer(role)))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Anonymous access to bikes is unauthorized")
    void testAnonymous() throws Exception {
        mvc.perform(post("/api/bikes").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/bikes/any")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Concurrent registrations for the last free dock: exactly one wins")
    void testConcurrentRegistrationsForTheLastDock() throws Exception {
        String terminalId = terminal(1);
        int attempts = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                BikeRequest request = new BikeRequest(unique("RACE"), BikeType.E_BIKE, BikeUsage.SHORT, terminalId);
                Callable<Boolean> attempt = () -> {
                    start.await();
                    try {
                        bikeService.register(request);
                        return true;
                    } catch (BusinessRuleViolationException e) {
                        assertThat(e).hasMessage("terminal is full");
                        return false;
                    }
                };
                results.add(pool.submit(attempt));
            }
            start.countDown();

            int accepted = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) {
                    accepted++;
                }
            }
            assertThat(accepted).isEqualTo(1);
            assertThat(bikeRepository.countByTerminalId(terminalId)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("The database itself refuses two bikes whose frame numbers differ only by case")
    void testFrameNumberConstraint() {
        Terminal terminal = terminalRepository.saveAndFlush(new Terminal(unique("t"), unique("Db"), 5, 40.6, -8.6));
        String frame = unique("UVS");
        bikeRepository.saveAndFlush(Bike.register(unique("b"), frame, BikeType.E_BIKE, BikeUsage.SHORT, terminal));

        assertThatThrownBy(() -> bikeRepository.saveAndFlush(
                Bike.register(unique("b"), frame.toLowerCase(), BikeType.E_BIKE, BikeUsage.SHORT, terminal)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }
}
