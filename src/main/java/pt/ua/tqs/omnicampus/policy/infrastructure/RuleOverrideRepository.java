package pt.ua.tqs.omnicampus.policy.infrastructure;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import pt.ua.tqs.omnicampus.policy.domain.RuleOverride;

@Repository
public interface RuleOverrideRepository extends JpaRepository<RuleOverride, String> {

    /** The override locked until the transaction ends, so concurrent rule changes audit one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from RuleOverride o where o.ruleKey = :key")
    Optional<RuleOverride> findByIdForUpdate(@Param("key") String key);
}
