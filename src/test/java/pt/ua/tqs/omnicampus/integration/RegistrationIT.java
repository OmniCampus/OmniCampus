package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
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
        String email = "ines." + UUID.randomUUID() + "@uvs.example";
        String body = mapper.writeValueAsString(Map.of(
            "email", email,
            "fullName", "Ines Carvalho",
            "password", "securepassword123"
        ));

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value(email))
            .andExpect(jsonPath("$.fullName").value("Ines Carvalho"))
            .andExpect(jsonPath("$.role").value("END_USER"));

        String loginBody = mapper.writeValueAsString(Map.of(
            "email", email,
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
        String local = "duplicate." + UUID.randomUUID();
        String body = mapper.writeValueAsString(Map.of(
            "email", local + "@uvs.example",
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
            "email", local.toUpperCase() + "@UVS.EXAMPLE",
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
        String email = "legacy." + UUID.randomUUID() + "@ua.pt";
        userRepository.save(new AppUser(UUID.randomUUID().toString(), email, "hash", "Legacy User", Role.END_USER));

        String body = mapper.writeValueAsString(Map.of(
            "email", email,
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

    @Test
    @DisplayName("The database itself refuses a second account with the same email, under the constraint the service maps")
    void testDuplicateEmailConstraint() {
        String email = "race." + UUID.randomUUID() + "@uvs.example";
        userRepository.saveAndFlush(new AppUser(UUID.randomUUID().toString(), email, "hash", "Race One", Role.END_USER));

        assertThatThrownBy(() -> userRepository.saveAndFlush(
                new AppUser(UUID.randomUUID().toString(), email, "hash", "Race Two", Role.END_USER)))
            .isInstanceOf(DataIntegrityViolationException.class)
            .satisfies(e -> assertThat(NestedExceptionUtils.getMostSpecificCause(e).getMessage())
                .contains("app_users_email_key"));
    }

    @Test
    @DisplayName("A deep link to the registration page is answered with the SPA")
    void testRegisterPageDeepLink() throws Exception {
        mvc.perform(get("/register"))
            .andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    @DisplayName("A password shorter than 8 characters is rejected and the problem detail names the field")
    void testShortPasswordRejected() throws Exception {
        String body = mapper.writeValueAsString(Map.of(
            "email", "short." + UUID.randomUUID() + "@uvs.example",
            "fullName", "Short Password",
            "password", "1234567"
        ));

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("password: must have at least 8 characters"));
    }

    @Test
    @DisplayName("A password longer than BCrypt's 72-byte limit is rejected as a validation error, not a 500")
    void testLongPasswordRejected() throws Exception {
        assertRegisterRejected("Long Password", "x".repeat(73), "password: must have at most 72 characters");
    }

    @Test
    @DisplayName("A full name longer than its 255-character column is rejected as a validation error, not a 500")
    void testLongFullNameRejected() throws Exception {
        assertRegisterRejected("x".repeat(256), "securepassword123", "fullName: must have at most 255 characters");
    }

    private void assertRegisterRejected(String fullName, String password, String detail) throws Exception {
        String body = mapper.writeValueAsString(Map.of(
            "email", "long." + UUID.randomUUID() + "@uvs.example",
            "fullName", fullName,
            "password", password
        ));

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value(detail));
    }
}
