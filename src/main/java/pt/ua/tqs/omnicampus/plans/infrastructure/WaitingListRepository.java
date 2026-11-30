package pt.ua.tqs.omnicampus.plans.infrastructure;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import pt.ua.tqs.omnicampus.plans.domain.WaitingListRequest;
import pt.ua.tqs.omnicampus.plans.domain.WaitingStatus;

@Repository
public interface WaitingListRepository extends JpaRepository<WaitingListRequest, String> {

    boolean existsByUserIdAndStatusIn(String userId, Collection<WaitingStatus> statuses);

    List<WaitingListRequest> findByUserIdOrderByRequestedAtDesc(String userId);
}
