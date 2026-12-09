package pt.ua.tqs.omnicampus.service;

import pt.ua.tqs.omnicampus.domain.FaultEvent;
import pt.ua.tqs.omnicampus.domain.TelemetryOutcome;
import pt.ua.tqs.omnicampus.domain.TelemetryReading;

/**
 * The one way telemetry enters the business logic (architecture proposal, D1). Adapters turn their messages into
 * readings and call {@link #accept}; a message that cannot become a reading is reported with {@link #rejectInvalid}.
 * Fault events of a bike take {@link #acceptFault}. Implementations never throw for a bad reading or fault, so one
 * message cannot stop the ingestion of the next.
 */
public interface TelemetryPort {

    TelemetryOutcome accept(TelemetryReading reading);

    /** A fault of a bike (SCRUM-82): it opens a maintenance ticket, unless a ticket of its code is still open. */
    TelemetryOutcome acceptFault(FaultEvent event);

    void rejectInvalid(String reason);
}
