package pt.ua.tqs.omnicampus.config;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

/**
 * Creates one demo account per staff role and two end users, named after the personas of the Product Specification,
 * when the {@code demo} profile is active (SCRUM-20, representative data). Registration only creates end users, so
 * the staff accounts can come only from here. The password comes from {@code DEMO_PASSWORD}, never from the
 * repository; without it no account is created. Existing accounts are left as they are, so it runs on every start.
 */
@Component
@Profile("demo")
@Order(DemoAccountsSeeder.ORDER)
public class DemoAccountsSeeder implements ApplicationRunner {

    /** The demo data loads in order: the fleet, the accounts, then their activity (SCRUM-24). */
    static final int ORDER = DemoFleetSeeder.ORDER + 1;

    /** The same minimum as registration (SCRUM-64). */
    static final int MIN_PASSWORD_LENGTH = 8;

    /** A demo account: synthetic data, on the fictional uvs.example domain. */
    public record DemoAccount(String email, String fullName, Role role) {
    }

    public static final List<DemoAccount> ACCOUNTS = List.of(
        new DemoAccount("sofia.martins@uvs.example", "Sofia Martins", Role.OPERATOR),
        new DemoAccount("bruno.matias@uvs.example", "Bruno Matias", Role.TECHNICIAN),
        new DemoAccount("helena.duarte@uvs.example", "Helena Duarte", Role.CLIENT_MANAGER),
        new DemoAccount("admin@uvs.example", "Platform Admin", Role.ADMIN),
        new DemoAccount("ines.carvalho@uvs.example", "Inês Carvalho", Role.END_USER),
        new DemoAccount("tomas.ribeiro@uvs.example", "Tomás Ribeiro", Role.END_USER));

    private static final Logger LOG = LoggerFactory.getLogger(DemoAccountsSeeder.class);

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final String password;

    public DemoAccountsSeeder(AppUserRepository users, PasswordEncoder encoder,
                              @Value("${app.demo.password:}") String password) {
        this.users = users;
        this.encoder = encoder;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (password == null || password.isBlank()) {
            LOG.warn("DEMO_PASSWORD is not set: no demo accounts created");
            return;
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                "DEMO_PASSWORD must have at least " + MIN_PASSWORD_LENGTH + " characters, as registration requires");
        }
        String hash = null;
        int created = 0;
        for (DemoAccount account : ACCOUNTS) {
            if (users.existsByEmail(account.email())) {
                continue;
            }
            if (hash == null) {
                hash = encoder.encode(password);
            }
            users.save(new AppUser(UUID.randomUUID().toString(), account.email(), hash, account.fullName(),
                account.role()));
            created++;
        }
        LOG.info("demo accounts: {} created, {} already present", created, ACCOUNTS.size() - created);
    }
}
