package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.security.CurrentUser;

class RoleTest {

    @ParameterizedTest(name = "{0} -> staff={1}")
    @DisplayName("Every role but the end user is staff")
    @CsvSource({"END_USER, false", "OPERATOR, true", "TECHNICIAN, true", "CLIENT_MANAGER, true", "ADMIN, true"})
    void testStaff(Role role, boolean staff) {
        assertThat(role.isStaff()).isEqualTo(staff);
    }

    @Test
    @DisplayName("The role of a signed-in user comes from their role authority")
    void testRoleOfAuthentication() {
        var technician = new UsernamePasswordAuthenticationToken("bruno@uvs.example", null,
            List.of(new SimpleGrantedAuthority("ROLE_TECHNICIAN")));
        var none = new UsernamePasswordAuthenticationToken("x@uvs.example", null, List.of());

        assertThat(CurrentUser.roleOf(technician)).isEqualTo(Role.TECHNICIAN);
        assertThatThrownBy(() -> CurrentUser.roleOf(none)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> Role.ofAuthority("TECHNICIAN")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Role.ofAuthority(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
