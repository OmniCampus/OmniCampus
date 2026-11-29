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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Runs the real migrations on a database that holds rows written before SCRUM-64. */
class LegacyUsersMigrationIT {

    private final String schema = "legacy_" + UUID.randomUUID().toString().replace("-", "");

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

    @Test
    @DisplayName("Legacy ROLE_USER rows become END_USER, emails become lower case, and upper case emails are refused afterwards")
    void testLegacyUsersNormalised() throws SQLException {
        flyway("1").migrate();
        try (Connection db = connect(); Statement sql = db.createStatement()) {
            sql.execute("INSERT INTO " + schema + ".app_users (id, email, password_hash, full_name, role)"
                + " VALUES ('u1', 'Joao@UA.pt', 'hash', 'Joao', 'ROLE_USER')");
        }

        flyway("latest").migrate();

        try (Connection db = connect(); Statement sql = db.createStatement()) {
            ResultSet row = sql.executeQuery("SELECT email, role FROM " + schema + ".app_users WHERE id = 'u1'");
            assertThat(row.next()).isTrue();
            assertThat(row.getString("email")).isEqualTo("joao@ua.pt");
            assertThat(row.getString("role")).isEqualTo("END_USER");

            assertThatThrownBy(() -> sql.execute("INSERT INTO " + schema + ".app_users (id, email, password_hash, full_name, role)"
                + " VALUES ('u2', 'Maria@ua.pt', 'hash', 'Maria', 'END_USER')"))
                .hasMessageContaining("app_users_email_lowercase");
        }
    }
}
