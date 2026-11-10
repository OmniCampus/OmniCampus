package pt.ua.tqs.omnicampus.integration;

import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Shared PostgreSQL testcontainer for integration tests.
 */
public final class PostgresTestContainer {

    private static final PostgreSQLContainer CONTAINER;

    static {
        CONTAINER = new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));
        CONTAINER.start();
        Runtime.getRuntime().addShutdownHook(new Thread(CONTAINER::stop));
    }

    private PostgresTestContainer() {
    }

    public static String jdbcUrl() {
        return CONTAINER.getJdbcUrl();
    }

    public static String username() {
        return CONTAINER.getUsername();
    }

    public static String password() {
        return CONTAINER.getPassword();
    }
}
