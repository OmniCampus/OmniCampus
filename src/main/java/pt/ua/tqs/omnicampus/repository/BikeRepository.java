package pt.ua.tqs.omnicampus.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.Terminal;

@Repository
public interface BikeRepository extends JpaRepository<Bike, String> {

    boolean existsByFrameNumberIgnoreCase(String frameNumber);

    long countByTerminalId(String terminalId);

    /** The bikes docked at a terminal (not ridden or in transit). */
    List<Bike> findByTerminalIsNotNull();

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
