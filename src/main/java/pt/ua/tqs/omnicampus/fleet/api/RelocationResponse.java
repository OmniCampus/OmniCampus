package pt.ua.tqs.omnicampus.fleet.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.fleet.domain.BikeRelocation;

/** A relocation of the bike's history (SCRUM-74): {@code inTransit} until the operator confirms its arrival. */
public record RelocationResponse(String id, String bikeId, String fromTerminalId, String toTerminalId, String startedBy,
                                 Instant startedAt, Instant arrivedAt, boolean inTransit) {

    public static RelocationResponse of(BikeRelocation relocation) {
        return new RelocationResponse(relocation.getId(), relocation.getBikeId(), relocation.getFromTerminalId(),
            relocation.getToTerminalId(), relocation.getStartedBy(), relocation.getStartedAt(),
            relocation.getArrivedAt(), relocation.getArrivedAt() == null);
    }
}
