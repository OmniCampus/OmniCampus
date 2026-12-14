package pt.ua.tqs.omnicampus.maintenance.api;

import pt.ua.tqs.omnicampus.domain.AppUser;

/** A technician a ticket can be assigned to (SCRUM-77): only what the operator needs to choose one. */
public record TechnicianResponse(String id, String name) {

    public static TechnicianResponse of(AppUser user) {
        return new TechnicianResponse(user.getId(), user.getFullName());
    }
}
