package pt.ua.tqs.omnicampus.payments.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import pt.ua.tqs.omnicampus.payments.infrastructure.RetryingPaymentGateway;
import pt.ua.tqs.omnicampus.payments.infrastructure.SimulatedPaymentGateway;
import pt.ua.tqs.omnicampus.payments.infrastructure.StripePaymentGateway;

/**
 * Binds the fine amounts ({@code app.fines.*}) and the payment gateway policy ({@code app.payments.*}). The sweep is
 * scheduled through SchedulingConfig, so {@code app.scheduling.enabled} turns it off (as in the test profile).
 */
@Configuration
@EnableConfigurationProperties({FineRules.class, PaymentSettings.class, DamagePriceList.class, StripeSettings.class})
public class PaymentsConfig {

    @Bean
    RetryingPaymentGateway paymentGateway(PaymentSettings settings, StripeSettings stripeSettings,
                                          @Value("${app.payments.provider:simulated}") String provider) {
        PaymentGateway adapter = switch (provider) {
            case "stripe" -> new StripePaymentGateway(stripeSettings);
            case "simulated" -> new SimulatedPaymentGateway();
            default -> throw new IllegalStateException("unknown payment provider: " + provider);
        };
        return new RetryingPaymentGateway(adapter, settings);
    }
}
