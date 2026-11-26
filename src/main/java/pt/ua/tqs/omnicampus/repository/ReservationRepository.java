package pt.ua.tqs.omnicampus.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.Reservation;
import pt.ua.tqs.omnicampus.domain.ReservationStatus;

@Repository
public interface ReservationRepository extends JpaRepository<Reservation, String> {

    boolean existsByUserIdAndStatus(String userId, ReservationStatus status);

    /** A user's reservations with their bikes, the latest first. */
    @Query("select r from Reservation r join fetch r.bike where r.userId = :userId order by r.startAt desc")
    List<Reservation> findByUserIdWithBike(@Param("userId") String userId);
}
