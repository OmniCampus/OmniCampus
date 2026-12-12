package pt.ua.tqs.omnicampus.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.Ride;
import pt.ua.tqs.omnicampus.domain.RideStatus;

@Repository
public interface RideRepository extends JpaRepository<Ride, String> {

    boolean existsByUserIdAndStatus(String userId, RideStatus status);

    /** Whether the user is riding this bike (SCRUM-75). */
    boolean existsByUserIdAndBikeIdAndStatus(String userId, String bikeId, RideStatus status);

    /** The last ride of the bike that ended: its rider had the bike last (SCRUM-60, BR-22). */
    Optional<Ride> findFirstByBikeIdAndEndedAtIsNotNullOrderByEndedAtDesc(String bikeId);

    /** The ride, locked until the transaction ends, so its damage is recorded once (SCRUM-60). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Ride r where r.id = :id")
    Optional<Ride> findByIdForUpdate(@Param("id") String id);

    /** A user's rides with their bikes, the latest first. */
    @Query("select r from Ride r join fetch r.bike where r.userId = :userId order by r.startedAt desc")
    List<Ride> findByUserIdWithBike(@Param("userId") String userId);
}
