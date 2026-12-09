package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import io.swagger.v3.oas.annotations.Hidden;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The OpenAPI description served to Swagger UI is complete (SCRUM-21, QA Manual 4.1): every endpoint of the API is
 * documented with a tag and a summary, and the bearer token can be used to try the protected ones.
 */
class OpenApiDocsIT extends AbstractOmniCampusIT {

    private static final String BEARER = "bearer-jwt";

    @Autowired
    private MockMvc mvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    private JsonNode docs;

    @BeforeEach
    void readTheDocs() throws Exception {
        String body = mvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        docs = new ObjectMapper().readTree(body);
    }

    @Test
    @DisplayName("The description names the API")
    void testInfo() {
        assertThat(docs.get("info").get("title").asString()).isEqualTo("OmniCampus API");
        assertThat(docs.get("info").get("description").asString()).isNotBlank();
    }

    @Test
    @DisplayName("Protected endpoints take the JWT as a bearer token")
    void testBearerScheme() {
        JsonNode scheme = docs.get("components").get("securitySchemes").get(BEARER);
        assertThat(scheme.get("type").asString()).isEqualTo("http");
        assertThat(scheme.get("scheme").asString()).isEqualTo("bearer");
        assertThat(scheme.get("bearerFormat").asString()).isEqualTo("JWT");
        assertThat(docs.get("security").get(0).has(BEARER)).isTrue();
    }

    @Test
    @DisplayName("Registering and logging in need no token")
    void testPublicEndpoints() {
        for (String path : List.of("/api/auth/register", "/api/auth/login")) {
            JsonNode security = docs.get("paths").get(path).get("post").get("security");
            assertThat(security).as(path).isNotNull();
            assertThat(security.isEmpty()).as(path).isTrue();
        }
    }

    @Test
    @DisplayName("Every endpoint of the API is documented with a tag and a summary")
    void testEveryEndpointDocumented() {
        List<String> undocumented = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : mappings.getHandlerMethods().entrySet()) {
            HandlerMethod handler = entry.getValue();
            if (handler.getBeanType().isAnnotationPresent(Hidden.class) || handler.hasMethodAnnotation(Hidden.class)) {
                continue;
            }
            for (String path : entry.getKey().getPatternValues()) {
                if (!path.startsWith("/api/")) {
                    continue;
                }
                entry.getKey().getMethodsCondition().getMethods().forEach(method -> {
                    JsonNode operation = docs.get("paths").path(path).path(method.name().toLowerCase(Locale.ROOT));
                    if (operation.isMissingNode() || operation.path("summary").asString("").isBlank()
                        || operation.path("tags").isEmpty()) {
                        undocumented.add(method + " " + path);
                    }
                });
            }
        }
        assertThat(undocumented).isEmpty();
    }

    @Test
    @DisplayName("The activity dashboard has its own tag, not the priority claims")
    void testActivityTag() {
        JsonNode tags = docs.get("paths").get("/api/me/activity").get("get").get("tags");

        assertThat(tags).hasSize(1);
        assertThat(tags.get(0).asString()).isEqualTo("Activity dashboard");
    }

    @Test
    @DisplayName("Every tag used by an operation is described")
    void testTagsDescribed() {
        List<String> described = new ArrayList<>();
        docs.get("tags").forEach(tag -> {
            assertThat(tag.path("description").asString("")).as(tag.get("name").asString()).isNotBlank();
            described.add(tag.get("name").asString());
        });
        docs.get("paths").forEach(path -> path.forEach(operation ->
            operation.path("tags").forEach(tag -> assertThat(described).contains(tag.asString()))));
    }
}
