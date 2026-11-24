package pt.ua.tqs.omnicampus.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.Bike;

@Repository
public interface BikeRepository extends JpaRepository<Bike, String> {

    boolean existsByFrameNumberIgnoreCase(String frameNumber);

    long countByTerminalId(String terminalId);

    /** The bikes docked at a terminal (not ridden or in transit). */
    List<Bike> findByTerminalIsNotNull();
}
