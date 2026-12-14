package pt.ua.tqs.omnicampus.fleet.infrastructure;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pt.ua.tqs.omnicampus.fleet.domain.BikeRelocation;

public interface BikeRelocationRepository extends JpaRepository<BikeRelocation, String> {

    /** The relocations of a bike, the latest first. */
    List<BikeRelocation> findByBikeIdOrderByStartedAtDescIdDesc(String bikeId);

    /** The relocations still in transit, the oldest first. */
    List<BikeRelocation> findByArrivedAtIsNullOrderByStartedAtAscIdAsc();

    /** The relocation of the bike still in transit, if any. */
    Optional<BikeRelocation> findByBikeIdAndArrivedAtIsNull(String bikeId);
}
