package pt.ua.tqs.omnicampus.integration;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Locale;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.Terminal;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

class TerminalIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private TerminalRepository terminalRepository;

    /** The database is shared by the whole run, so every terminal name is unique per test. */
    private static String unique(String name) {
        return name + " " + UUID.randomUUID().toString().substring(0, 8);
    }

    private String bearer(Role role) {
        return "Bearer " + tokenProvider.generateToken(role.name().toLowerCase() + "@uvs.example", role);
    }

    private ResultActions register(Role role, String name, int docks,
            double latitude, double longitude) throws Exception {
        String body = """
            {"name":"%s","docks":%d,"latitude":%s,"longitude":%s}""".formatted(name, docks, latitude, longitude);
        return mvc.perform(post("/api/terminals").header("Authorization", bearer(role))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("A registered terminal appears in the list with all its docks free")
    void testRegisterTerminal() throws Exception {
        String name = unique("Library");
        register(Role.OPERATOR, name, 12, 40.6303, -8.6575)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value(name))
            .andExpect(jsonPath("$.freeDocks").value(12));

        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.name=='" + name + "')].freeDocks").value(hasItem(12)));
    }

    @Test
    @DisplayName("A second terminal with the same name is rejected")
    void testDuplicateName() throws Exception {
        String name = unique("Canteen");
        register(Role.OPERATOR, name, 8, 40.63, -8.65).andExpect(status().isCreated());

        register(Role.OPERATOR, name.toLowerCase(Locale.ROOT) + " ", 4, 40.64, -8.66)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("terminal name already in use"));
    }

    @ParameterizedTest(name = "docks={0} lat={1} lon={2} -> 400")
    @DisplayName("Invalid docks or location are rejected with a validation error")
    @CsvSource({"0, 40.6, -8.6", "-3, 40.6, -8.6", "5, 90.1, -8.6", "5, -90.1, -8.6", "5, 40.6, 180.1", "5, 40.6, -180.1"})
    void testInvalidTerminal(int docks, double latitude, double longitude) throws Exception {
        register(Role.OPERATOR, unique("Invalid"), docks, latitude, longitude)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("A name longer than 255 characters is rejected with a validation error")
    void testNameTooLong() throws Exception {
        register(Role.OPERATOR, "x".repeat(256), 5, 40.6, -8.6).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A blank name is rejected with a validation error")
    void testBlankName() throws Exception {
        register(Role.OPERATOR, "  ", 5, 40.6, -8.6).andExpect(status().isBadRequest());
    }

    private String registerAndGetId(String name) throws Exception {
        String json = register(Role.OPERATOR, unique(name), 10, 40.6, -8.6).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    @Test
    @DisplayName("A terminal holding bikes cannot be deactivated")
    void testDeactivateWithBikes() throws Exception {
        String id = registerAndGetId(unique("Holding"));
        String bike = """
            {"frameNumber":"%s","type":"E_BIKE","usage":"SHORT","terminalId":"%s"}"""
            .formatted(unique("HOLD").replace(' ', '-'), id);
        mvc.perform(post("/api/bikes").header("Authorization", bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(bike))
            .andExpect(status().isCreated());

        mvc.perform(patch("/api/terminals/" + id + "/deactivate").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("terminal still holds bikes"));
        Assertions.assertTrue(terminalRepository.findById(id).orElseThrow().isActive());
    }

    @Test
    @DisplayName("An empty terminal is deactivated")
    void testDeactivateEmpty() throws Exception {
        String id = registerAndGetId(unique("Empty"));

        mvc.perform(patch("/api/terminals/" + id + "/deactivate").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("A deactivated terminal is hidden from end users but still listed for operators")
    void testDeactivatedTerminalHiddenFromEndUsers() throws Exception {
        String id = registerAndGetId("Closed");
        mvc.perform(patch("/api/terminals/" + id + "/deactivate").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isOk());

        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')]").isEmpty());
        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')]").isNotEmpty());
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Technicians, client managers and admins also see deactivated terminals")
    @EnumSource(value = Role.class, names = {"TECHNICIAN", "CLIENT_MANAGER", "ADMIN"})
    void testDeactivatedTerminalListedForStaff(Role role) throws Exception {
        String id = registerAndGetId(unique("Closed"));
        mvc.perform(patch("/api/terminals/" + id + "/deactivate").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isOk());

        mvc.perform(get("/api/terminals").header("Authorization", bearer(role)))
            .andExpect(jsonPath("$[?(@.id=='" + id + "')].active").value(org.hamcrest.Matchers.hasItem(false)));
    }

    @Test
    @DisplayName("Deactivating an unknown terminal is not found")
    void testDeactivateUnknown() throws Exception {
        mvc.perform(patch("/api/terminals/nope/deactivate").header("Authorization", bearer(Role.OPERATOR)))
            .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @DisplayName("Only operators and admins may write terminals")
    @EnumSource(value = Role.class, names = {"END_USER", "TECHNICIAN", "CLIENT_MANAGER"})
    void testWritesForbidden(Role role) throws Exception {
        register(role, unique("Forbidden"), 5, 40.6, -8.6).andExpect(status().isForbidden());

        String id = registerAndGetId(unique("Guarded"));
        mvc.perform(patch("/api/terminals/" + id + "/deactivate").header("Authorization", bearer(role)))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("An admin may register a terminal")
    void testAdminMayRegister() throws Exception {
        register(Role.ADMIN, unique("Admin's"), 5, 40.6, -8.6).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Anonymous access to every terminal endpoint is unauthorized")
    void testAnonymous() throws Exception {
        mvc.perform(get("/api/terminals")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/terminals").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/terminals/nope/deactivate")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @DisplayName("A missing latitude or longitude is rejected instead of defaulting to 0")
    @ValueSource(strings = {"{\"name\":\"NoLat\",\"docks\":5,\"longitude\":-8.6}",
        "{\"name\":\"NoLon\",\"docks\":5,\"latitude\":40.6}"})
    void testMissingCoordinate(String body) throws Exception {
        mvc.perform(post("/api/terminals").header("Authorization", bearer(Role.OPERATOR))
            .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A missing number of docks is reported as missing, not as 0 docks")
    void testMissingDocks() throws Exception {
        mvc.perform(post("/api/terminals").header("Authorization", bearer(Role.OPERATOR))
            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"NoDocks\",\"latitude\":40.6,\"longitude\":-8.6}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("docks: must not be null"));
    }

    @Test
    @DisplayName("The database itself refuses two terminals whose names differ only by case")
    void testDuplicateNameConstraint() {
        String name = unique("Gym");
        terminalRepository.saveAndFlush(new Terminal(UUID.randomUUID().toString(), name, 5, 40.6, -8.6));

        Assertions.assertThrows(
            DataIntegrityViolationException.class,
            () -> terminalRepository.saveAndFlush(
                new Terminal(UUID.randomUUID().toString(), name.toUpperCase(Locale.ROOT), 5, 40.6, -8.6)));
    }
}
