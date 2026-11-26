package pt.ua.tqs.omnicampus.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.Terminal;

@Repository
public interface TerminalRepository extends JpaRepository<Terminal, String> {
    boolean existsByNameIgnoreCase(String name);

    List<Terminal> findByActiveTrue();

    /** One statement, so a bike docked between a check and a save cannot be lost; returns the rows changed. */
    @Modifying(clearAutomatically = true)
    @Query("update Terminal t set t.active = false where t.id = :id and t.bikeCount = 0")
    int deactivateIfEmpty(@Param("id") String id);
}
