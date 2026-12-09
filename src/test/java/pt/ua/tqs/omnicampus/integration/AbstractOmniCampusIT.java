package pt.ua.tqs.omnicampus.integration;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractOmniCampusIT {

    @Autowired
    private AppUserRepository users;

    @Autowired
    private JwtTokenProvider tokens;

    /**
     * A bearer token of an account of this profile, created on first use: listing the terminals needs the group of a
     * real user (BR-04), so a token for a made-up email is not enough.
     */
    protected String bearerOf(Role role) {
        String email = role.name().toLowerCase() + "@uvs.example";
        users.findByEmail(email).orElseGet(
            () -> users.save(new AppUser(UUID.randomUUID().toString(), email, "hash", "Test " + role, role)));
        return "Bearer " + tokens.generateToken(email, role);
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", PostgresTestContainer::jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestContainer::username);
        registry.add("spring.datasource.password", PostgresTestContainer::password);
    }
}
