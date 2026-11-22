package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

class RegistrationIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AppUserRepository userRepository;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("Registration creates an END_USER account that can log in")
    void testSuccessfulRegistration() throws Exception {
        String body = mapper.writeValueAsString(Map.of(
            "email", "ines.carvalho@uvs.example",
            "fullName", "Ines Carvalho",
            "password", "securepassword123"
        ));

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value("ines.carvalho@uvs.example"))
            .andExpect(jsonPath("$.fullName").value("Ines Carvalho"))
            .andExpect(jsonPath("$.role").value("END_USER"));

        String loginBody = mapper.writeValueAsString(Map.of(
            "email", "ines.carvalho@uvs.example",
            "password", "securepassword123"
        ));

        mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isString());
    }

    @Test
    @DisplayName("Registering an email twice is rejected as already in use")
    void testDuplicateEmail() throws Exception {
        String body = mapper.writeValueAsString(Map.of(
            "email", "duplicate.user@uvs.example",
            "fullName", "Duplicate User",
            "password", "securepassword123"
        ));

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated());

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("email already in use"));

        String mixedCase = mapper.writeValueAsString(Map.of(
            "email", "Duplicate.User@UVS.EXAMPLE",
            "fullName", "Duplicate User",
            "password", "securepassword123"
        ));
        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mixedCase))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("email already in use"));
    }

    @Test
    @DisplayName("Registration of an existing account outside the allowed domain is reported as duplicate")
    void testDuplicateTakesPrecedenceOverDomain() throws Exception {
        userRepository.save(new AppUser("legacy-1", "legacy@ua.pt", "hash", "Legacy User", Role.END_USER));

        String body = mapper.writeValueAsString(Map.of(
            "email", "legacy@ua.pt",
            "fullName", "Legacy User",
            "password", "securepassword123"
        ));

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("email already in use"));
    }

    @Test
    @DisplayName("Registering an email outside the allowed domains is rejected")
    void testEmailDomainNotAllowed() throws Exception {
        String body = mapper.writeValueAsString(Map.of(
            "email", "someone@other.example",
            "fullName", "Someone Else",
            "password", "securepassword123"
        ));

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("email domain not allowed"));
    }
}
