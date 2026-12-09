package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.service.UserService;

class UserServiceTest {

    private static final String EMAIL = "rui.almeida@uvs.example";

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final UserService service = new UserService(users);

    @Test
    @DisplayName("The group of a user is read from the account (BR-04)")
    void testGroupOf() {
        when(users.findByEmail(EMAIL)).thenReturn(
            Optional.of(new AppUser("u-1", EMAIL, "hash", "Rui Almeida", Role.END_USER, UserGroup.STAFF)));

        assertThat(service.groupOf(EMAIL)).isEqualTo(UserGroup.STAFF);
    }

    @Test
    @DisplayName("The group of an unknown account is a 404, not a silent student (BR-04)")
    void testGroupOfUnknownUser() {
        assertThatThrownBy(() -> service.groupOf("ghost@uvs.example"))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessage("user not found");
    }
}
