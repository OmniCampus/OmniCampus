package pt.ua.tqs.omnicampus.bdd;

import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import pt.ua.tqs.omnicampus.integration.MosquittoTestContainer;
import pt.ua.tqs.omnicampus.integration.PostgresTestContainer;

@CucumberContextConfiguration
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public class CucumberSpringConfig {

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", PostgresTestContainer::jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestContainer::username);
        registry.add("spring.datasource.password", PostgresTestContainer::password);
        // The acceptance scenarios of SCRUM-81 go through the real MQTT adapter.
        registry.add("app.telemetry.mqtt.enabled", () -> "true");
        registry.add("app.telemetry.mqtt.url", MosquittoTestContainer::url);
        registry.add("app.telemetry.mqtt.retry-interval", () -> "500ms");
    }
}
