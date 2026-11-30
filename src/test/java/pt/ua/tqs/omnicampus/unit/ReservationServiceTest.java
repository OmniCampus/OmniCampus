package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.ReservationAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.service.ReservationService;

class ReservationServiceTest {

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final ReservationService service = new ReservationService(users);

    @Test
    @DisplayName("An end user can list their own reservations")
    void testOwnReservations() {
        when(users.findByEmail("me@uvs.example")).thenReturn(Optional.of(user("me", Role.END_USER)));

        assertThat(service.list("me@uvs.example", "me")).isEmpty();
    }

    @Test
    @DisplayName("Reading another user's reservations is refused in the service")
    void testOtherUsersReservationsRejected() {
        when(users.findByEmail("me@uvs.example")).thenReturn(Optional.of(user("me", Role.END_USER)));

        assertThatThrownBy(() -> service.list("me@uvs.example", "other"))
            .isInstanceOf(ReservationAccessDeniedException.class)
            .hasMessage("cannot access another user's reservations");
    }

    @Test
    @DisplayName("An unknown caller is refused rather than served someone else's data")
    void testUnknownCallerRejected() {
        when(users.findByEmail("missing@uvs.example")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.list("missing@uvs.example", null))
            .isInstanceOf(ReservationAccessDeniedException.class);
    }

    private static AppUser user(String id, Role role) {
        return new AppUser(id, id + "@uvs.example", "hash", "Test User", role);
    }
}
