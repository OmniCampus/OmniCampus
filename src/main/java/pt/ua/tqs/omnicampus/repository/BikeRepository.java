package pt.ua.tqs.omnicampus.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.Bike;

@Repository
public interface BikeRepository extends JpaRepository<Bike, String> {

    boolean existsByFrameNumberIgnoreCase(String frameNumber);

    long countByTerminalId(String terminalId);

    @Query("select new pt.ua.tqs.omnicampus.repository.TerminalBikeCount(b.terminal.id, count(b)) "
        + "from Bike b where b.terminal is not null group by b.terminal.id")
    List<TerminalBikeCount> countDockedByTerminal();
}
