package pt.ua.tqs.omnicampus.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import pt.ua.tqs.omnicampus.domain.Terminal;

@Repository
public interface TerminalRepository extends JpaRepository<Terminal, String> {

    boolean existsByNameIgnoreCase(String name);

    List<Terminal> findByActiveTrue();

    /**
     * Locks the terminal row until the transaction ends. Bike registration and terminal deactivation both take
     * this lock, so a bike cannot take the last free dock twice, nor be docked at a terminal being deactivated.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Terminal t where t.id = :id")
    Optional<Terminal> findByIdForUpdate(@Param("id") String id);
}
