package pt.ua.tqs.omnicampus.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on the scheduled jobs of the platform, such as the no-show check of reservations (SCRUM-48). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
