package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

class RoleAccessIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @ParameterizedTest(name = "{0} on the {1} area -> {2}")
    @DisplayName("Access depends on the role and the area")
    @CsvSource({
        "END_USER, operator, 403",
        "OPERATOR, operator, 200",
        "TECHNICIAN, operator, 200",
        "TECHNICIAN, client, 403",
        "CLIENT_MANAGER, client, 200",
        "CLIENT_MANAGER, admin, 403",
        "ADMIN, admin, 200",
        "ADMIN, operator, 200",
        "ADMIN, client, 200",
        "ADMIN, user, 200",
        "END_USER, user, 200",
        "OPERATOR, user, 403"
    })
    void testAccessByRole(Role role, String area, int expectedStatus) throws Exception {
        String token = tokenProvider.generateToken(role.name().toLowerCase() + "@uvs.example", role);

        mvc.perform(get("/api/" + area + "/" + endpointOf(area))
                .header("Authorization", "Bearer " + token))
            .andExpect(status().is(expectedStatus));
    }

    @ParameterizedTest(name = "anonymous {0} -> 401")
    @DisplayName("An anonymous request to a protected endpoint is unauthorized")
    @ValueSource(strings = {
        "/api/operator/fleet", "/api/client/overview", "/api/admin/dashboard",
        "/api/user/bookings", "/api/nodes", "/api/reservations"
    })
    void testAnonymousRequest(String path) throws Exception {
        mvc.perform(get(path))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("WWW-Authenticate", "Bearer"));
    }

    private static String endpointOf(String area) {
        return switch (area) {
            case "operator" -> "fleet";
            case "client" -> "overview";
            case "admin" -> "dashboard";
            default -> "bookings";
        };
    }
}
