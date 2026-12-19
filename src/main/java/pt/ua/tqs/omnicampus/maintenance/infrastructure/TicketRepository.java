package pt.ua.tqs.omnicampus.maintenance.infrastructure;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;
import pt.ua.tqs.omnicampus.maintenance.domain.ProblemCategory;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketSeverity;
import pt.ua.tqs.omnicampus.maintenance.domain.TicketStatus;

@Repository
public interface TicketRepository extends JpaRepository<MaintenanceTicket, String> {

    /** The ticket locked until the transaction ends, so a close and a reassignment cannot overwrite each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from MaintenanceTicket t where t.id = :id")
    Optional<MaintenanceTicket> findByIdForUpdate(@Param("id") String id);

    /** A technician's tickets in this status, the nearest deadline first and by id when the deadlines are equal. */
    List<MaintenanceTicket> findByAssignedTechnicianIdAndStatusOrderByDeadlineAscIdAsc(String technicianId,
                                                                                    TicketStatus status);

    /**
     * Whether a fault of this code already has a ticket of the bike that is not closed (BR-29): repeated faults open
     * no second ticket while one is open.
     */
    boolean existsByBikeIdAndFaultCodeAndStatusNot(String bikeId, String faultCode, TicketStatus status);

    /** Whether users already reported this problem with the bike in a ticket that is not closed (SCRUM-75). */
    boolean existsByBikeIdAndCategoryAndStatusNot(String bikeId, ProblemCategory category, TicketStatus status);

    /** How many reports of this severity the user has in tickets that are not closed (SCRUM-75). */
    long countByReporterIdAndSeverityAndStatusNot(String reporterId, TicketSeverity severity, TicketStatus status);

    /** The tickets opened by a user's problem reports, the latest first (SCRUM-75). */
    List<MaintenanceTicket> findByReporterIdOrderByOpenedAtDescIdAsc(String reporterId);

    /** The tickets not in this status: with CLOSED, the open and assigned tickets of the operator's queue. */
    List<MaintenanceTicket> findByStatusNot(TicketStatus status);

    /** The tickets of a bike, the latest first. */
    List<MaintenanceTicket> findByBikeIdOrderByOpenedAtDescIdAsc(String bikeId);

    /** Whether the bike ever had a ticket, open or closed (the demo activity of SCRUM-24 opens one only once). */
    boolean existsByBikeId(String bikeId);
}
