package pt.ua.tqs.omnicampus.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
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

    /** A user's rides with their bikes, the latest first. */
    @Query("select r from Ride r join fetch r.bike where r.userId = :userId order by r.startedAt desc")
    List<Ride> findByUserIdWithBike(@Param("userId") String userId);
}
