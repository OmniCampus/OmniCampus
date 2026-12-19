package pt.ua.tqs.omnicampus.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;

@Repository
public interface ReservationRepository extends JpaRepository<Reservation, String> {

    boolean existsByUserIdAndStatus(String userId, ReservationStatus status);

    /** Whether the user has a reservation of this bike in this status (SCRUM-75). */
    boolean existsByUserIdAndBikeIdAndStatus(String userId, String bikeId, ReservationStatus status);

    /** The user's reservation in this status, with its bike; a user has at most one active one (BR-07). */
    @Query("select r from Reservation r join fetch r.bike where r.userId = :userId and r.status = :status")
    Optional<Reservation> findByUserIdAndStatus(@Param("userId") String userId,
                                                @Param("status") ReservationStatus status);

    /** A reservation with its bike, to cancel it (SCRUM-48). */
    @Query("select r from Reservation r join fetch r.bike where r.id = :id")
    Optional<Reservation> findByIdWithBike(@Param("id") String id);

    /** The ids of the reservations in this status whose period started at or before {@code cutoff} (BR-09). */
    @Query("select r.id from Reservation r where r.status = :status and r.startAt <= :cutoff")
    List<String> findIdsByStatusStartedBy(@Param("status") ReservationStatus status, @Param("cutoff") Instant cutoff);

    /**
     * The id of the user's reservation in this status whose period started at or before {@code cutoff} (BR-09), read
     * without loading the reservation or its bike, so a later expiry in its own transaction cannot leave them stale.
     */
    @Query("select r.id from Reservation r where r.userId = :userId and r.status = :status and r.startAt <= :cutoff")
    Optional<String> findIdByUserIdAndStatusStartedBy(@Param("userId") String userId,
                                                      @Param("status") ReservationStatus status,
                                                      @Param("cutoff") Instant cutoff);

    /** The user of a reservation, read without loading it, so it can be locked first (BR-09). */
    @Query("select r.userId from Reservation r where r.id = :id")
    Optional<String> findUserIdById(@Param("id") String id);

    /** A user's reservations with their bikes, the latest first. */
    @Query("select r from Reservation r join fetch r.bike where r.userId = :userId order by r.startAt desc")
    List<Reservation> findByUserIdWithBike(@Param("userId") String userId);

    /** How many no-shows the user's reservations that started at or after {@code since} became (BR-21, SCRUM-59). */
    long countByUserIdAndStatusAndStartAtGreaterThanEqual(String userId, ReservationStatus status, Instant since);
}
