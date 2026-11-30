package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Runs V3 on a database that already holds terminals written under V2, with their provisional bike_count. */
class BikesMigrationIT {

    private final String schema = "bikes_" + UUID.randomUUID().toString().replace("-", "");

    private Flyway flyway(String target) {
        return Flyway.configure()
            .dataSource(PostgresTestContainer.jdbcUrl(), PostgresTestContainer.username(), PostgresTestContainer.password())
            .schemas(schema)
            .target(target)
            .load();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(
            PostgresTestContainer.jdbcUrl(), PostgresTestContainer.username(), PostgresTestContainer.password());
    }

    private void insertTerminal(String id, int bikeCount) throws SQLException {
        try (Connection db = connect(); Statement sql = db.createStatement()) {
            sql.execute("INSERT INTO " + schema + ".terminals (id, name, docks, latitude, longitude, bike_count)"
                + " VALUES ('" + id + "', '" + id + "', 10, 40.6, -8.6, " + bikeCount + ")");
        }
    }

    @Test
    @DisplayName("Terminals without bikes counted migrate, and bike_count is gone")
    void testEmptyTerminalsMigrate() throws SQLException {
        flyway("2").migrate();
        insertTerminal("empty", 0);

        flyway("latest").migrate();

        try (Connection db = connect(); Statement sql = db.createStatement()) {
            ResultSet column = sql.executeQuery("SELECT count(*) FROM information_schema.columns"
                + " WHERE table_schema = '" + schema + "' AND table_name = 'terminals' AND column_name = 'bike_count'");
            assertThat(column.next()).isTrue();
            assertThat(column.getInt(1)).isZero();
            ResultSet terminal = sql.executeQuery("SELECT active FROM " + schema + ".terminals WHERE id = 'empty'");
            assertThat(terminal.next()).isTrue();
        }
    }

    @Test
    @DisplayName("A terminal with bikes counted stops the migration instead of losing them (BR-27)")
    void testCountedBikesStopTheMigration() throws SQLException {
        flyway("2").migrate();
        insertTerminal("holding", 5);

        assertThatThrownBy(() -> flyway("latest").migrate())
            .isInstanceOf(FlywayException.class)
            .hasStackTraceContaining("terminals.bike_count holds data");

        try (Connection db = connect(); Statement sql = db.createStatement()) {
            ResultSet count = sql.executeQuery("SELECT bike_count FROM " + schema + ".terminals WHERE id = 'holding'");
            assertThat(count.next()).isTrue();
            assertThat(count.getInt(1)).isEqualTo(5);
        }
    }
}
