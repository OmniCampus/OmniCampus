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
    @DisplayName("Legacy ROLE_* rows get the current role names, emails become lower case, and upper case emails are refused afterwards")
    void testLegacyUsersNormalised() throws SQLException {
        flyway("1").migrate();
        try (Connection db = connect(); Statement sql = db.createStatement()) {
            sql.execute("INSERT INTO " + schema + ".app_users (id, email, password_hash, full_name, role)"
                + " VALUES ('u1', 'Joao@UA.pt', 'hash', 'Joao', 'ROLE_USER')");
            sql.execute("INSERT INTO " + schema + ".app_users (id, email, password_hash, full_name, role)"
                + " VALUES ('u3', 'op@ua.pt', 'hash', 'Op', 'ROLE_OPERATOR'), ('u4', 'admin@ua.pt', 'hash', 'Admin', 'ROLE_ADMIN')");
        }

        flyway("latest").migrate();

        try (Connection db = connect(); Statement sql = db.createStatement()) {
            ResultSet row = sql.executeQuery("SELECT email, role FROM " + schema + ".app_users WHERE id = 'u1'");
            assertThat(row.next()).isTrue();
            assertThat(row.getString("email")).isEqualTo("joao@ua.pt");
            assertThat(row.getString("role")).isEqualTo("END_USER");

            ResultSet staff = sql.executeQuery("SELECT role FROM " + schema + ".app_users WHERE id IN ('u3', 'u4') ORDER BY id");
            assertThat(staff.next()).isTrue();
            assertThat(staff.getString("role")).isEqualTo("OPERATOR");
            assertThat(staff.next()).isTrue();
            assertThat(staff.getString("role")).isEqualTo("ADMIN");

            assertThatThrownBy(() -> sql.execute("INSERT INTO " + schema + ".app_users (id, email, password_hash, full_name, role)"
                + " VALUES ('u2', 'Maria@ua.pt', 'hash', 'Maria', 'END_USER')"))
                .hasMessageContaining("app_users_email_lowercase");
        }
    }
}
