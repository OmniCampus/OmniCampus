package pt.ua.tqs.omnicampus.service;

import java.time.Duration;
import java.time.Instant;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;

/**
 * The configurable values of BR-04 ({@code app.availability.*}); the client sets them with SCRUM-84.
 *
 * @param telemetryMaxAge a bike is offered only while its last telemetry is younger than this (default 5 minutes)
 * @param batteryThreshold a bike is offered only with at least this battery percentage (default 20)
 */
@ConfigurationProperties("app.availability")
public record AvailabilityRules(@DefaultValue("5m") Duration telemetryMaxAge, @DefaultValue("20") int batteryThreshold) {

    public AvailabilityRules {
        if (batteryThreshold < 0 || batteryThreshold > 100) {
            throw new IllegalArgumentException("app.availability.battery-threshold must be between 0 and 100");
        }
    }

    /** The criteria a bike must meet at {@code now}. */
    public AvailabilityCriteria at(Instant now) {
        return new AvailabilityCriteria(now.minus(telemetryMaxAge), batteryThreshold);
    }
}
