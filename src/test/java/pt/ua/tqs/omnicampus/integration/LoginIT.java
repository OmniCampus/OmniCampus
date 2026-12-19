package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

class LoginIT extends AbstractOmniCampusIT {

    private static final String PASSWORD = "securepassword123";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("A registered user with the correct password receives a token and their role")
    void testSuccessfulLogin() throws Exception {
        String email = registerUser("login.ok", true);

        String response = mvc.perform(login(email, PASSWORD))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.type").value("Bearer"))
            .andExpect(jsonPath("$.email").value(email))
            .andExpect(jsonPath("$.fullName").value("Test User"))
            .andExpect(jsonPath("$.role").value("END_USER"))
            .andReturn()
            .getResponse()
            .getContentAsString();

        String token = mapper.readTree(response).get("token").asText();
        assertThat(tokenProvider.validateToken(token)).isTrue();
        assertThat(tokenProvider.getUsernameFromToken(token)).isEqualTo(email);
        assertThat(tokenProvider.getRoleFromToken(token)).isEqualTo(Role.END_USER);
    }

    @Test
    @DisplayName("An email with surrounding spaces and upper case still logs in")
    void testPaddedEmailLogsIn() throws Exception {
        String email = registerUser("login.padded", true);

        mvc.perform(login("  " + email.toUpperCase() + " ", PASSWORD))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    @DisplayName("A wrong password is rejected with a generic invalid credentials message")
    void testWrongPassword() throws Exception {
        String email = registerUser("login.wrong", true);

        mvc.perform(login(email, "not-the-password"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("WWW-Authenticate", "Bearer"))
            .andExpect(jsonPath("$.detail").value("invalid credentials"));
    }

    @Test
    @DisplayName("The token of an account disabled after login is refused at once, not when it expires")
    void testTokenOfDisabledAccountRefused() throws Exception {
        String email = registerUser("login.later.disabled", true);
        String token = mapper.readTree(mvc.perform(login(email, PASSWORD)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).get("token").asText();
        mvc.perform(get("/api/reservations").header("Authorization", "Bearer " + token)).andExpect(status().isOk());

        AppUser user = userRepository.findByEmail(email).orElseThrow();
        user.setEnabled(false);
        userRepository.save(user);

        mvc.perform(get("/api/reservations").header("Authorization", "Bearer " + token))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("WWW-Authenticate", "Bearer"));
    }

    @Test
    @DisplayName("An unknown email is rejected with the same generic message")
    void testUnknownEmail() throws Exception {
        mvc.perform(login("nobody." + UUID.randomUUID() + "@uvs.example", PASSWORD))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.detail").value("invalid credentials"));
    }

    @Test
    @DisplayName("A disabled account is rejected even with the correct password")
    void testDisabledAccount() throws Exception {
        String email = registerUser("login.disabled", false);

        mvc.perform(login(email, PASSWORD))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.detail").value("invalid credentials"));
    }

    @Test
    @DisplayName("Logout is a stateless no-op that returns 204")
    void testLogout() throws Exception {
        mvc.perform(post("/api/auth/logout"))
            .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("A deep link to the login page is answered with the SPA")
    void testLoginPageDeepLink() throws Exception {
        mvc.perform(get("/login"))
            .andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    @DisplayName("A deep link to a role home page is answered with the SPA")
    void testHomePageDeepLink() throws Exception {
        mvc.perform(get("/home/end-user"))
            .andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("A deep link to any page of the app is answered with the SPA, without a token")
    @ValueSource(strings = {"/plans", "/profile", "/terminals/lib", "/operator/fleet", "/technician/work-list",
        "/client/rules", "/client/claims"})
    void testAppDeepLinks(String path) throws Exception {
        mvc.perform(get(path))
            .andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    @DisplayName("The self-hosted font and its licence are served without authentication")
    void testFontIsPublic() throws Exception {
        mvc.perform(get("/fonts/HankenGrotesk-Variable.woff2"))
            .andExpect(status().isOk());
        mvc.perform(get("/fonts/OFL.txt"))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("The brand logo images are served without authentication")
    void testLogoIsPublic() throws Exception {
        mvc.perform(get("/logo.png"))
            .andExpect(status().isOk());
        mvc.perform(get("/logo-dark.png"))
            .andExpect(status().isOk());
    }

    private String registerUser(String prefix, boolean enabled) {
        String email = prefix + "." + UUID.randomUUID() + "@uvs.example";
        AppUser user = new AppUser(
            UUID.randomUUID().toString(),
            email,
            passwordEncoder.encode(PASSWORD),
            "Test User",
            Role.END_USER
        );
        user.setEnabled(enabled);
        userRepository.save(user);
        return email;
    }

    private MockHttpServletRequestBuilder login(String email, String password) throws Exception {
        return post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsString(Map.of("email", email, "password", password)));
    }
}
