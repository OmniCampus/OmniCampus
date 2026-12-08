package pt.ua.tqs.omnicampus.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import pt.ua.tqs.omnicampus.domain.AppUser;

@Repository
public interface AppUserRepository extends JpaRepository<AppUser, String> {
    Optional<AppUser> findByEmail(String email);

    /**
     * Locks the user's row until the transaction ends. Reserving and starting a ride both take this lock, so one user
     * cannot get a reservation and a ride at the same time with concurrent requests (BR-07).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.email = :email")
    Optional<AppUser> findByEmailForUpdate(@Param("email") String email);

    /** The same lock, taken by the no-show check, which knows the user only by id (SCRUM-48). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.id = :id")
    Optional<AppUser> findByIdForUpdate(@Param("id") String id);
    boolean existsByEmail(String email);
}
