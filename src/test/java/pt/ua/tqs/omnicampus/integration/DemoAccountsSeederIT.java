package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.config.DemoAccountsSeeder;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

/** The demo accounts can log in with their role on a real database (rolled back after each test). */
@Transactional
class DemoAccountsSeederIT extends AbstractOmniCampusIT {

    private static final String PASSWORD = "demo-password-1";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private PasswordEncoder encoder;

    @ParameterizedTest(name = "{0} logs in as {1}")
    @DisplayName("Each demo account logs in with DEMO_PASSWORD and gets its role")
    @CsvSource({
        "sofia.martins@uvs.example, OPERATOR",
        "bruno.matias@uvs.example, TECHNICIAN",
        "helena.duarte@uvs.example, CLIENT_MANAGER",
        "admin@uvs.example, ADMIN",
        "ines.carvalho@uvs.example, END_USER",
        "tomas.ribeiro@uvs.example, END_USER"
    })
    void testDemoAccountsLogIn(String email, String role) throws Exception {
        users.findByEmail(email).ifPresent(users::delete);
        DemoAccountsSeeder seeder = new DemoAccountsSeeder(users, encoder, PASSWORD);

        seeder.run(null);
        seeder.run(null);

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.role").value(role));
    }
}
