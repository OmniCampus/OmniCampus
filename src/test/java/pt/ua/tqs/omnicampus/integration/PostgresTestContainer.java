package pt.ua.tqs.omnicampus.integration;

import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Shared PostgreSQL testcontainer for integration tests.
 */
public final class PostgresTestContainer {

    private static final PostgreSQLContainer CONTAINER;

    static {
        // Every cached Spring context keeps its own connection pool; together they pass the default limit of 100.
        CONTAINER = new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
            .withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=300");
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
