package pt.ua.tqs.omnicampus.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;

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

    /** The enabled accounts of a role, by name: whom the operator can assign a ticket to (SCRUM-77). */
    List<AppUser> findByRoleAndEnabledTrueOrderByFullNameAscIdAsc(Role role);

    /**
     * The accounts with one of these roles whose email or name matches the lower-case LIKE pattern, by email
     * (SCRUM-69). A backslash escapes the wildcards of the text searched for.
     */
    @Query("select u from AppUser u where u.role in :roles"
        + " and (lower(u.email) like :pattern escape '\\' or lower(u.fullName) like :pattern escape '\\') order by u.email")
    List<AppUser> search(@Param("pattern") String pattern, @Param("roles") Collection<Role> roles);

    /**
     * Locks the enabled admins, so the last one cannot be removed by two concurrent changes (SCRUM-69). They are locked
     * in one order, so two changes never wait for each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.role = pt.ua.tqs.omnicampus.domain.Role.ADMIN and u.enabled = true"
        + " order by u.id")
    List<AppUser> findEnabledAdminsForUpdate();
}
