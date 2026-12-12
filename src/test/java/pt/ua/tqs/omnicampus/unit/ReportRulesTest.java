package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import pt.ua.tqs.omnicampus.maintenance.application.MaintenanceConfig;
import pt.ua.tqs.omnicampus.maintenance.application.ReportRules;
import pt.ua.tqs.omnicampus.maintenance.domain.ProblemCategory;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;

/** SCRUM-75, BR-29: the rule values of the problem reports, bound from {@code app.maintenance.reports}. */
class ReportRulesTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
        .withUserConfiguration(MaintenanceConfig.class);

    @Test
    @DisplayName("The configured categories are the safety ones, and the limit is the configured one")
    void testBinding() {
        context.withPropertyValues("app.maintenance.reports.safety=LIGHTS,TYRE",
            "app.maintenance.reports.max-open-safety=5").run(started -> {
                ReportRules rules = started.getBean(ReportRules.class);
                assertThat(rules.severityOf(ProblemCategory.LIGHTS)).isEqualTo(TicketSeverity.HIGH);
                assertThat(rules.severityOf(ProblemCategory.BRAKES)).isEqualTo(TicketSeverity.NORMAL);
                assertThat(rules.maxOpenSafety()).isEqualTo(5);
            });
    }

    @Test
    @DisplayName("A misspelt safety category stops the start-up: it would downgrade a safety report")
    void testUnknownCategory() {
        context.withPropertyValues("app.maintenance.reports.safety=BRAKE,LOCK")
            .run(started -> assertThat(started).hasFailed());
    }

    @ParameterizedTest
    @DisplayName("A limit below 1 stops the start-up: nobody could report a safety problem")
    @ValueSource(ints = {0, -1})
    void testInvalidLimit(int limit) {
        context.withPropertyValues("app.maintenance.reports.max-open-safety=" + limit)
            .run(started -> assertThat(started).hasFailed());
    }
}
