package pt.ua.tqs.omnicampus.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    /**
     * The docks of a terminal taken (BR-05): by the bikes docked there and by those relocated to it, in transit
     * (SCRUM-74), whose dock is kept for their arrival.
     */
    @Query("select count(b) from Bike b left join b.terminal t left join b.relocatingTo r where t.id = :id or r.id = :id")
    long countDocksTaken(@Param("id") String terminalId);

    /** The bike, locked until the transaction ends, so its state cannot change while it is checked (SCRUM-75). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bike b where b.id = :id")
    Optional<Bike> findByIdForUpdate(@Param("id") String id);

    /**
     * Per terminal and type, the docks taken (as in {@link #countDocksTaken}: a bike in transit takes the dock kept for
     * it at its target, SCRUM-74) and the bikes available for short use, counted in the database so the
     * terminal list does not load the fleet. The availability condition mirrors
     * {@link Bike#isAvailableForShortUse(AvailabilityCriteria)}, including fresh telemetry (SCRUM-81) and the battery
     * threshold (SCRUM-50); AvailabilityIT checks that both count the same bikes.
     */
    @Query("select new pt.ua.tqs.omnicampus.repository.TerminalBikeCount(coalesce(r.id, t.id), b.type, count(b), "
        + "sum(case when b.state = :state and b.usage = :usage and r.id is null "
        + "and b.lastTelemetryAt > :telemetrySince "
        + "and b.batteryPct >= :batteryThreshold then 1L else 0L end)) "
        + "from Bike b left join b.terminal t left join b.relocatingTo r "
        + "where t.id is not null or r.id is not null group by coalesce(r.id, t.id), b.type")
    List<TerminalBikeCount> countDockedByTerminalAndType(
        @Param("state") BikeState offeredState, @Param("usage") BikeUsage offeredUsage,
        @Param("telemetrySince") Instant telemetrySince, @Param("batteryThreshold") int batteryThreshold);

    /**
     * A free plan bike of this type, docked, locked until the transaction ends (SCRUM-51); bikes locked by a concurrent
     * subscription are skipped, so two subscribers never get the same bike.
     */
    @Query(value = "SELECT * FROM bikes WHERE bike_usage = 'PLAN' AND type = :type AND state = 'AVAILABLE'"
        + " AND open_tickets = 0 AND terminal_id IS NOT NULL AND relocating_to_terminal_id IS NULL"
        + " ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED",
        nativeQuery = true)
    Optional<Bike> findFreePlanBikeForUpdate(@Param("type") String type);

    /** Every bike in the docks of a terminal, whatever its pool and state (SCRUM-43). */
    List<Bike> findByTerminalId(String terminalId);

    /**
     * The bike with this frame number, compared as stored (upper case, BR-27), with what a telemetry reading needs:
     * where it is docked, its battery and when the battery last rose (BR-10).
     */
    @Query("select new pt.ua.tqs.omnicampus.repository.BikeTelemetryState(b.id, t.id, b.batteryPct, b.batteryRoseAt, b.state) "
        + "from Bike b left join b.terminal t where upper(b.frameNumber) = :frameNumber")
    Optional<BikeTelemetryState> findTelemetryStateByFrameNumber(@Param("frameNumber") String frameNumber);

    /**
     * The docked bikes below 100 % whose battery has not risen since {@code since}: their docks are not charging
     * (BR-10). Mirrors {@code DockCharging.isNotCharging}; ChargingIT checks that both flag the same bikes.
     */
    @Query("select b from Bike b join fetch b.terminal where b.batteryPct < 100 and b.batteryRoseAt <= :since "
        + "order by b.batteryRoseAt")
    List<Bike> findNotCharging(@Param("since") Instant since);

    /**
     * Stores a telemetry reading as the bike's last known state, only if it is newer than the one stored (BR-32).
     * One conditional statement keeps concurrent readings in order, and a bulk update does not increment the
     * version, so telemetry never makes a reservation fail. Returns 0 when the reading is out of order.
     *
     * <p>A bike in transit keeps no dock, whatever it reports (SCRUM-74): it may still report the terminal it left, whose
     * dock is already free for another bike, and only the operator confirms its arrival. The statement itself checks
     * it, so a reading that crosses the start of the relocation does not dock the bike again.
     */
    @Modifying
    @Query("""
        update Bike b set b.batteryPct = :battery, b.charging = :charging, b.latitude = :latitude,
            b.longitude = :longitude, b.locked = :locked, b.terminal = case when b.relocatingTo is null then :terminal else null end,
            b.lastTelemetryAt = :at, b.batteryRoseAt = :batteryRoseAt
        where b.id = :id and (b.lastTelemetryAt is null or b.lastTelemetryAt < :at)""")
    int applyTelemetry(@Param("id") String id, @Param("battery") int battery, @Param("charging") boolean charging,
                       @Param("latitude") Double latitude, @Param("longitude") Double longitude,
                       @Param("locked") boolean locked, @Param("terminal") Terminal terminal, @Param("at") Instant at,
                       @Param("batteryRoseAt") Instant batteryRoseAt);

    /**
     * The bikes not retired that never reported or whose last reading is not after {@code since} (SCRUM-85): the same
     * boundary as {@link Bike#isAvailableForShortUse(AvailabilityCriteria)}, so a bike is either fresh or stale.
     */
    @Query("""
        select count(b) from Bike b
        where b.state <> pt.ua.tqs.omnicampus.domain.BikeState.RETIRED
          and (b.lastTelemetryAt is null or b.lastTelemetryAt <= :since)""")
    long countStaleTelemetry(@Param("since") Instant since);
}
