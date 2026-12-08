package pt.ua.tqs.omnicampus.config;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

/**
 * Loads the simulator's demo fleet when the {@code demo} profile is active (SCRUM-81). It is data, not schema, so it
 * is not a Flyway migration: turning the profile off later leaves the migration history untouched.
 */
@Component
@Profile("demo")
@Order(DemoFleetSeeder.ORDER)
public class DemoFleetSeeder implements ApplicationRunner {

    /** The demo data loads in order: the fleet, the accounts, then their activity (SCRUM-24). */
    static final int ORDER = 1;

    static final String SCRIPT = "db/demo/demo-fleet.sql";
    private static final Logger LOG = LoggerFactory.getLogger(DemoFleetSeeder.class);

    private final DataSource dataSource;

    public DemoFleetSeeder(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        new ResourceDatabasePopulator(new ClassPathResource(SCRIPT)).execute(dataSource);
        LOG.info("demo fleet loaded from {}", SCRIPT);
    }
}
