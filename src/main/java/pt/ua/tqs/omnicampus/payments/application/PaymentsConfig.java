package pt.ua.tqs.omnicampus.payments.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import pt.ua.tqs.omnicampus.payments.infrastructure.RetryingPaymentGateway;
import pt.ua.tqs.omnicampus.payments.infrastructure.SimulatedPaymentGateway;

/**
 * Binds the fine amounts ({@code app.fines.*}) and the payment gateway policy ({@code app.payments.*}). The sweep is
 * scheduled through SchedulingConfig, so {@code app.scheduling.enabled} turns it off (as in the test profile).
 */
@Configuration
@EnableConfigurationProperties({FineRules.class, PaymentSettings.class, DamagePriceList.class})
public class PaymentsConfig {

    @Bean
    RetryingPaymentGateway paymentGateway(PaymentSettings settings) {
        return new RetryingPaymentGateway(new SimulatedPaymentGateway(), settings);
    }
}
