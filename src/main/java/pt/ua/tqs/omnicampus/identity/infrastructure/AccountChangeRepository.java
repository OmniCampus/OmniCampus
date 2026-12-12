package pt.ua.tqs.omnicampus.identity.infrastructure;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.identity.domain.AccountChange;

@Repository
public interface AccountChangeRepository extends JpaRepository<AccountChange, String> {

    /** The changes of an account, the oldest first. */
    List<AccountChange> findByUserIdOrderByChangedAtAscIdAsc(String userId);
}
