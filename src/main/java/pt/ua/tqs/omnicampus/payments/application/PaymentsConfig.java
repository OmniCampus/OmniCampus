package pt.ua.tqs.omnicampus.payments.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds the fine amounts ({@code app.fines.*}). */
@Configuration
@EnableConfigurationProperties(FineRules.class)
public class PaymentsConfig {
}
