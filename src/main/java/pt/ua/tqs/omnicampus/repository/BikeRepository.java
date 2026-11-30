package pt.ua.tqs.omnicampus.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.AvailabilityCriteria;
import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeUsage;
import pt.ua.tqs.omnicampus.domain.Terminal;

@Repository
public interface BikeRepository extends JpaRepository<Bike, String> {

    boolean existsByFrameNumberIgnoreCase(String frameNumber);

    long countByTerminalId(String terminalId);

    /**
     * Per terminal and type, the bikes docked and those available for short use, counted in the database so the
     * terminal list does not load the fleet. The availability condition mirrors
     * {@link Bike#isAvailableForShortUse(AvailabilityCriteria)}, including fresh telemetry (SCRUM-81) and the battery
     * threshold (SCRUM-50); AvailabilityIT checks that both count the same bikes.
     */
    @Query("select new pt.ua.tqs.omnicampus.repository.TerminalBikeCount(b.terminal.id, b.type, count(b), "
        + "sum(case when b.state = :state and b.usage = :usage and b.lastTelemetryAt > :telemetrySince "
        + "and b.batteryPct >= :batteryThreshold then 1L else 0L end)) "
        + "from Bike b where b.terminal is not null group by b.terminal.id, b.type")
    List<TerminalBikeCount> countDockedByTerminalAndType(
        @Param("state") BikeState offeredState, @Param("usage") BikeUsage offeredUsage,
        @Param("telemetrySince") Instant telemetrySince, @Param("batteryThreshold") int batteryThreshold);

    /** The id of the bike with this frame number, compared as stored (upper case, BR-27). */
    @Query("select b.id from Bike b where upper(b.frameNumber) = :frameNumber")
    Optional<String> findIdByFrameNumber(@Param("frameNumber") String frameNumber);

    /**
     * Stores a telemetry reading as the bike's last known state, only if it is newer than the one stored (BR-32).
     * One conditional statement keeps concurrent readings in order, and a bulk update does not increment the
     * version, so telemetry never makes a reservation fail. Returns 0 when the reading is out of order.
     */
    @Modifying
    @Query("""
        update Bike b set b.batteryPct = :battery, b.charging = :charging, b.latitude = :latitude,
            b.longitude = :longitude, b.locked = :locked, b.terminal = :terminal, b.lastTelemetryAt = :at
        where b.id = :id and (b.lastTelemetryAt is null or b.lastTelemetryAt < :at)""")
    int applyTelemetry(@Param("id") String id, @Param("battery") int battery, @Param("charging") boolean charging,
                       @Param("latitude") Double latitude, @Param("longitude") Double longitude,
                       @Param("locked") boolean locked, @Param("terminal") Terminal terminal, @Param("at") Instant at);
}
