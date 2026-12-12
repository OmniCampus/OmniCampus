package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import pt.ua.tqs.omnicampus.maintenance.application.MaintenanceConfig;
import pt.ua.tqs.omnicampus.maintenance.application.SlaRules;

/** SCRUM-79, BR-30: the at-risk share, bound from {@code app.maintenance.sla.at-risk-percent}. */
class SlaRulesTest {

    private static final String AT_RISK_PERCENT = "app.maintenance.sla.at-risk-percent=";

    private final ApplicationContextRunner context = new ApplicationContextRunner()
        .withUserConfiguration(MaintenanceConfig.class);

    @ParameterizedTest
    @DisplayName("The at-risk share is the configured one, from 1 to 99 %")
    @ValueSource(ints = {1, 10, 99})
    void testAtRiskPercent(int percent) {
        context.withPropertyValues(AT_RISK_PERCENT + percent).run(started ->
            assertThat(started.getBean(SlaRules.class).atRiskPercent()).isEqualTo(percent));
    }

    @ParameterizedTest
    @DisplayName("A share that would flag no ticket, or every ticket, stops the start-up")
    @ValueSource(ints = {-1, 0, 100, 250})
    void testInvalidAtRiskPercent(int percent) {
        context.withPropertyValues(AT_RISK_PERCENT + percent).run(started -> assertThat(started).hasFailed());
    }
}
