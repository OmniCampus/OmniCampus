package pt.ua.tqs.omnicampus.bdd.steps;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.stereotype.Component;

import io.cucumber.spring.ScenarioScope;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Per-scenario REST state plus a JSON-over-HTTP sender, shared by all step classes. */
@Component
@ScenarioScope
public class ApiSession {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @LocalServerPort
    private int port;

    private HttpResponse<String> lastResponse;
    private String email;
    private String password;
    private String token;
    private String expectedRejection;
    private int expectedStatus = 409;
    private final List<Runnable> rejectionChecks = new ArrayList<>();

    public String baseUrl() {
        return "http://localhost:" + port;
    }

    /** Sends a JSON request (body may be null) and stores the response; the bearer token is sent if set. */
    public HttpResponse<String> send(String method, String path, Object body) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl() + path))
            .header("Content-Type", "application/json")
            .method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try {
            lastResponse = CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return lastResponse;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Runs set-up calls without a trace: the scenario keeps its token and the response it is about to check. */
    public <T> T aside(Supplier<T> calls) {
        HttpResponse<String> response = lastResponse;
        String previousToken = token;
        try {
            return calls.get();
        } finally {
            lastResponse = response;
            token = previousToken;
        }
    }

    public int status() {
        return lastResponse.statusCode();
    }

    public String contentType() {
        return lastResponse.headers().firstValue("Content-Type").orElse("");
    }

    public JsonNode json() {
        return JSON.readTree(lastResponse.body());
    }

    public String email() {
        return email;
    }

    public String password() {
        return password;
    }

    public void credentials(String newEmail, String newPassword) {
        this.email = newEmail;
        this.password = newPassword;
    }

    public String token() {
        return token;
    }

    public void token(String newToken) {
        this.token = newToken;
    }

    /** The rejection message the current scenario expects, set by the step that sends the rejected request. */
    public void expectRejection(String message) {
        expectRejection(409, message);
    }

    /** A rejection with this HTTP status, such as 403 for another user's data, and this message. */
    public void expectRejection(int status, String message) {
        this.expectedStatus = status;
        this.expectedRejection = message;
    }

    public String expectedRejection() {
        return expectedRejection;
    }

    public int expectedStatus() {
        return expectedStatus;
    }

    /** A check that a rejected operation changed nothing, run by the generic rejection step after its own checks. */
    public void afterRejection(Runnable check) {
        rejectionChecks.add(check);
    }

    public List<Runnable> rejectionChecks() {
        return List.copyOf(rejectionChecks);
    }
}
