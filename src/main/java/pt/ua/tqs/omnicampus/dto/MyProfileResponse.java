package pt.ua.tqs.omnicampus.dto;

import java.util.List;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.PriorityTier;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.domain.UserGroup;

/** The end user's own profile (SCRUM-67): their group, their claims and the tier those claims produce. */
public record MyProfileResponse(
    String id,
    String email,
    String fullName,
    Role role,
    UserGroup group,
    int tier,
    List<PriorityClaimResponse> claims
) {

    public static MyProfileResponse of(AppUser user, PriorityTier tier, List<PriorityClaimResponse> claims) {
        return new MyProfileResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole(),
            user.getUserGroup(), tier.rank(), claims);
    }
}
