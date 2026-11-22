package pt.ua.tqs.omnicampus.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.Terminal;

@Repository
public interface TerminalRepository extends JpaRepository<Terminal, String> {
    boolean existsByNameIgnoreCase(String name);
}
