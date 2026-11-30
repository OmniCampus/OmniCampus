package pt.ua.tqs.omnicampus.maintenance.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.maintenance.domain.MaintenanceTicket;

@Repository
public interface TicketRepository extends JpaRepository<MaintenanceTicket, String> {
}
