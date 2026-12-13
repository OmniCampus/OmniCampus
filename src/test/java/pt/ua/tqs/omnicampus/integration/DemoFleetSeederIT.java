package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.config.DemoFleetSeeder;

/** The demo fleet matches the simulator's and can be loaded on every start (rolled back after the test). */
@Transactional
class DemoFleetSeederIT extends AbstractOmniCampusIT {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("The demo fleet has the simulator's five terminals and bikes UVS-0001 to UVS-0020, and reloading it changes nothing")
    void testSeedIsIdempotent() {
        DemoFleetSeeder seeder = new DemoFleetSeeder(dataSource);

        seeder.run(null);
        seeder.run(null);

        List<String> terminals = jdbc.queryForList(
            "SELECT id FROM terminals WHERE id IN ('library', 'engineering', 'rectory', 'residences', 'sports-hall')",
            String.class);
        assertThat(terminals).hasSize(5);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bikes WHERE id LIKE 'demo-%'", Long.class)).isEqualTo(20);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bikes WHERE frame_number BETWEEN 'UVS-0001' AND 'UVS-0020'"
            + " AND state = 'AVAILABLE' AND terminal_id = 'library'", Long.class)).isEqualTo(4);
    }

    @Test
    @DisplayName("The demo fleet has every bike type for short use, and UVS-0016 to UVS-0019 are plan bikes (SCRUM-24)")
    void testFleetIsRepresentative() {
        new DemoFleetSeeder(dataSource).run(null);

        assertThat(jdbc.queryForList("SELECT DISTINCT type FROM bikes WHERE id LIKE 'demo-%' AND bike_usage = 'SHORT'",
            String.class)).containsExactlyInAnyOrder("E_BIKE", "CARGO_BIKE", "ADAPTED_BIKE");
        assertThat(jdbc.queryForList("SELECT frame_number || ' ' || type FROM bikes WHERE id LIKE 'demo-%'"
            + " AND bike_usage = 'PLAN' ORDER BY frame_number", String.class))
            .containsExactly("UVS-0016 E_BIKE", "UVS-0017 E_BIKE", "UVS-0018 CARGO_BIKE", "UVS-0019 CARGO_BIKE");
    }
}
