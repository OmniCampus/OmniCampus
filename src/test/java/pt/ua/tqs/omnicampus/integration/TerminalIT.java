package pt.ua.tqs.omnicampus.integration;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

class TerminalIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private String bearer(Role role) {
        return "Bearer " + tokenProvider.generateToken(role.name().toLowerCase() + "@uvs.example", role);
    }

    private org.springframework.test.web.servlet.ResultActions register(Role role, String name, int docks,
            double latitude, double longitude) throws Exception {
        String body = """
            {"name":"%s","docks":%d,"latitude":%s,"longitude":%s}""".formatted(name, docks, latitude, longitude);
        return mvc.perform(post("/api/terminals").header("Authorization", bearer(role))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("A registered terminal appears in the list with all its docks free")
    void testRegisterTerminal() throws Exception {
        register(Role.OPERATOR, "Library", 12, 40.6303, -8.6575)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Library"))
            .andExpect(jsonPath("$.freeDocks").value(12));

        mvc.perform(get("/api/terminals").header("Authorization", bearer(Role.END_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.name=='Library')].freeDocks").value(hasItem(12)));
    }

    @Test
    @DisplayName("A second terminal with the same name is rejected")
    void testDuplicateName() throws Exception {
        register(Role.OPERATOR, "Canteen", 8, 40.63, -8.65).andExpect(status().isCreated());

        register(Role.OPERATOR, "canteen ", 4, 40.64, -8.66).andExpect(status().isConflict());
    }

    @ParameterizedTest(name = "docks={0} lat={1} lon={2} -> 400")
    @DisplayName("Invalid docks or location are rejected with a validation error")
    @CsvSource({"0, 40.6, -8.6", "-3, 40.6, -8.6", "5, 90.1, -8.6", "5, -90.1, -8.6", "5, 40.6, 180.1", "5, 40.6, -180.1"})
    void testInvalidTerminal(int docks, double latitude, double longitude) throws Exception {
        register(Role.OPERATOR, "Invalid " + docks + latitude + longitude, docks, latitude, longitude)
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A blank name is rejected with a validation error")
    void testBlankName() throws Exception {
        register(Role.OPERATOR, "  ", 5, 40.6, -8.6).andExpect(status().isBadRequest());
    }
}
