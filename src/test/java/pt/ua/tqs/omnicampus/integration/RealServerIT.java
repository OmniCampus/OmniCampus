package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/** Real HTTP: MockMvc skips the container's /error dispatch, which is where 403/400 became 401. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class RealServerIT {

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", PostgresTestContainer::jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestContainer::username);
        registry.add("spring.datasource.password", PostgresTestContainer::password);
    }

    @LocalServerPort
    int port;

    @Autowired
    JwtTokenProvider tokens;

    private HttpResponse<String> send(String method, String path, Role role, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        if (role != null) {
            request.header("Authorization", "Bearer " + tokens.generateToken("user@uvs.example", role));
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void assertProblem(HttpResponse<String> response, int status) {
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
            .startsWith("application/problem+json");
        assertThat(response.body()).contains("\"status\":" + status);
    }

    @Test
    @DisplayName("END_USER on the operator area gets 403")
    void forbiddenOverRealHttp() throws Exception {
        HttpResponse<String> response = send("GET", "/api/operator/not-charging-docks", Role.END_USER, null);

        assertThat(response.statusCode()).isEqualTo(403);
        assertProblem(response, 403);
    }

    @Test
    @DisplayName("Anonymous on a protected endpoint gets 401")
    void unauthorizedOverRealHttp() throws Exception {
        HttpResponse<String> response = send("GET", "/api/operator/not-charging-docks", null, null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertProblem(response, 401);
    }

    @Test
    @DisplayName("Invalid register body gets 400")
    void validationErrorOverRealHttp() throws Exception {
        HttpResponse<String> response = send("POST", "/api/auth/register", null,
            "{\"email\":\"\",\"password\":\"secret\",\"fullName\":\"A\"}");

        assertThat(response.statusCode()).isEqualTo(400);
        assertProblem(response, 400);
    }

    @Test
    @DisplayName("A terminal with 0 docks gets a 400 problem detail")
    void zeroDocksOverRealHttp() throws Exception {
        HttpResponse<String> response = send("POST", "/api/terminals", Role.OPERATOR,
            "{\"name\":\"Zero\",\"docks\":0,\"latitude\":40.6,\"longitude\":-8.6}");

        assertThat(response.statusCode()).isEqualTo(400);
        assertProblem(response, 400);
        assertThat(response.body()).contains("\"detail\"");
    }
}
