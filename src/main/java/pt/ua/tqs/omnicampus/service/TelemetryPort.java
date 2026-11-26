package pt.ua.tqs.omnicampus.service;

import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;

/**
 * The one way telemetry enters the business logic (architecture proposal, D1). Adapters turn their messages into
 * readings and call {@link #accept}; a message that cannot become a reading is reported with {@link #rejectInvalid}.
 * Implementations never throw for a bad reading, so one message cannot stop the ingestion of the next.
 */
public interface TelemetryPort {

    TelemetryOutcome accept(TelemetryReading reading);

    void rejectInvalid(String reason);
}
