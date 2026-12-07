package pt.ua.tqs.omnicampus.payments.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Binds the fine amounts ({@code app.fines.*}) and the payment gateway policy ({@code app.payments.*}). */
@Configuration
@EnableConfigurationProperties({FineRules.class, PaymentSettings.class})
@EnableScheduling
public class PaymentsConfig {
}
