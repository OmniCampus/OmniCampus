package pt.ua.tqs.omnicampus.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.domain.CampusNode;

@Repository
public interface CampusNodeRepository extends JpaRepository<CampusNode, String> {
}
