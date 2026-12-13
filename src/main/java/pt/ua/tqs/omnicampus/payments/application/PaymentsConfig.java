package pt.ua.tqs.omnicampus.payments.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Binds the fine amounts ({@code app.fines.*}) and the payment gateway policy ({@code app.payments.*}). The sweep is
 * scheduled through SchedulingConfig, so {@code app.scheduling.enabled} turns it off (as in the test profile).
 */
@Configuration
@EnableConfigurationProperties({FineRules.class, PaymentSettings.class, DamagePriceList.class})
public class PaymentsConfig {
}
