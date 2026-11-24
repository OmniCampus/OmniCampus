package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

class ReservationAccessIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Test
    @DisplayName("An end user cannot request the reservations of another user")
    void testOtherUsersReservationsForbidden() throws Exception {
        AppUser caller = seed("res.caller", Role.END_USER);
        AppUser other = seed("res.other", Role.END_USER);

        mvc.perform(get("/api/reservations").param("userId", other.getId())
                .header("Authorization", bearer(caller)))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("An end user can list their own reservations, with or without userId")
    void testOwnReservations() throws Exception {
        AppUser caller = seed("res.own", Role.END_USER);

        mvc.perform(get("/api/reservations").param("userId", caller.getId())
                .header("Authorization", bearer(caller)))
            .andExpect(status().isOk())
            .andExpect(content().json("[]"));
        mvc.perform(get("/api/reservations").header("Authorization", bearer(caller)))
            .andExpect(status().isOk())
            .andExpect(content().json("[]"));
    }

    @Test
    @DisplayName("An admin can list the reservations of any user")
    void testAdminReadsAnyUser() throws Exception {
        AppUser admin = seed("res.admin", Role.ADMIN);
        AppUser other = seed("res.target", Role.END_USER);

        mvc.perform(get("/api/reservations").param("userId", other.getId())
                .header("Authorization", bearer(admin)))
            .andExpect(status().isOk());
    }

    private AppUser seed(String prefix, Role role) {
        String email = prefix + "." + UUID.randomUUID() + "@uvs.example";
        return userRepository.save(new AppUser(UUID.randomUUID().toString(), email, "hash", "Test User", role));
    }

    private String bearer(AppUser user) {
        return "Bearer " + tokenProvider.generateToken(user.getEmail(), user.getRole());
    }
}
