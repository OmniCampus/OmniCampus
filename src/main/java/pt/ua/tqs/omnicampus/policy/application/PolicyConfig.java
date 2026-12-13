package pt.ua.tqs.omnicampus.policy.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds the defaults of the rules the policy module owns ({@code app.policy.*}). */
@Configuration
@EnableConfigurationProperties(PolicyDefaults.class)
public class PolicyConfig {
}
