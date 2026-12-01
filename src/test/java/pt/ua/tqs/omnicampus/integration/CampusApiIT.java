package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.dto.LoginRequest;
import pt.ua.tqs.omnicampus.dto.RegisterRequest;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

class CampusApiIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("GET /api/health is publicly accessible without token")
    void testHealthEndpoint() throws Exception {
        mvc.perform(get("/api/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"))
            .andExpect(jsonPath("$.message").value("OmniCampus API is operational"));
    }

    @Test
    @DisplayName("GET /api/nodes requires authentication (401 when unauthenticated)")
    void testNodesEndpointRequiresAuth() throws Exception {
        mvc.perform(get("/api/nodes"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("User registration and login flow generates valid JWT token")
    void testRegisterAndLoginFlow() throws Exception {
        String email = "new.user." + UUID.randomUUID() + "@uvs.example";
        RegisterRequest registerReq = new RegisterRequest(
            email,
            "securepassword123",
            "New User",
            null
        );

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(registerReq)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.token").isString())
            .andExpect(jsonPath("$.email").value(email))
            .andExpect(jsonPath("$.role").value("END_USER"));

        // Login with correct credentials
        LoginRequest loginReq = new LoginRequest(email, "securepassword123");
        String loginResponse = mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(loginReq)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isString())
            .andReturn().getResponse().getContentAsString();

        String token = mapper.readTree(loginResponse).get("token").asText();

        // Duplicate registration -> 409 CONFLICT
        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(registerReq)))
            .andExpect(status().isConflict());

        // Login with wrong password -> 401 UNAUTHORIZED
        mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new LoginRequest(email, "wrongpassword"))))
            .andExpect(status().isUnauthorized());

        // Login with nonexistent email -> 401 UNAUTHORIZED
        mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new LoginRequest("nonexistent@ua.pt", "password"))))
            .andExpect(status().isUnauthorized());

        // Access authenticated nodes endpoint with bearer token
        mvc.perform(get("/api/nodes")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value("node-core-1"));

        // Access with malformed / non-bearer authorization header
        mvc.perform(get("/api/nodes")
                .header("Authorization", "Basic 123456"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("RBAC: End user cannot access operator endpoint, but operator can")
    void testRbacEnforcement() throws Exception {
        String userToken = jwtTokenProvider.generateToken("student@ua.pt", Role.END_USER);
        String operatorToken = jwtTokenProvider.generateToken("ops@ua.pt", Role.OPERATOR);
        String adminToken = jwtTokenProvider.generateToken("admin@ua.pt", Role.ADMIN);

        // User tries operator endpoint -> 403 Forbidden
        mvc.perform(get("/api/operator/fleet")
                .header("Authorization", "Bearer " + userToken))
            .andExpect(status().isForbidden());

        // Operator accesses operator endpoint -> 200 OK
        mvc.perform(get("/api/operator/fleet")
                .header("Authorization", "Bearer " + operatorToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scope").value("OPERATOR_OR_TECHNICIAN"));

        // Admin accesses admin endpoint -> 200 OK
        mvc.perform(get("/api/admin/dashboard")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scope").value("ADMIN_ONLY"));

        // User accesses user bookings -> 200 OK
        mvc.perform(get("/api/user/bookings")
                .header("Authorization", "Bearer " + userToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scope").value("USER"));
    }
}
