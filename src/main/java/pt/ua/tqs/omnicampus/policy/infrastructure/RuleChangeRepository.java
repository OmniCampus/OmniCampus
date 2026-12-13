package pt.ua.tqs.omnicampus.policy.infrastructure;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.policy.domain.RuleChange;

@Repository
public interface RuleChangeRepository extends JpaRepository<RuleChange, String> {
    List<RuleChange> findAllByOrderByChangedAtDesc();
}
