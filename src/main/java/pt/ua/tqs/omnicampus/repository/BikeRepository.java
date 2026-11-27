package pt.ua.tqs.omnicampus.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.Bike;
import pt.ua.tqs.omnicampus.domain.BikeState;
import pt.ua.tqs.omnicampus.domain.BikeUsage;

@Repository
public interface BikeRepository extends JpaRepository<Bike, String> {

    boolean existsByFrameNumberIgnoreCase(String frameNumber);

    long countByTerminalId(String terminalId);

    /**
     * Per terminal and type, the bikes docked and those available for short use, counted in the database so the
     * terminal list does not load the fleet. The availability condition mirrors {@link Bike#isAvailableForShortUse()};
     * AvailabilityIT checks that both count the same bikes.
     */
    @Query("select new pt.ua.tqs.omnicampus.repository.TerminalBikeCount(b.terminal.id, b.type, count(b), "
        + "sum(case when b.state = :state and b.usage = :usage then 1L else 0L end)) "
        + "from Bike b where b.terminal is not null group by b.terminal.id, b.type")
    List<TerminalBikeCount> countDockedByTerminalAndType(
        @Param("state") BikeState offeredState, @Param("usage") BikeUsage offeredUsage);
}
