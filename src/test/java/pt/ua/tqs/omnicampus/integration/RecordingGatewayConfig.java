package pt.ua.tqs.omnicampus.integration;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import pt.ua.tqs.omnicampus.payments.infrastructure.RetryingPaymentGateway;

/** Records the calls the platform makes to the payment gateway, on top of the adapter it uses (SCRUM-61). */
@TestConfiguration(proxyBeanMethods = false)
public class RecordingGatewayConfig {

    @Bean
    @Primary
    public RecordingPaymentGateway recordingPaymentGateway(RetryingPaymentGateway gateway) {
        return new RecordingPaymentGateway(gateway);
    }
}
