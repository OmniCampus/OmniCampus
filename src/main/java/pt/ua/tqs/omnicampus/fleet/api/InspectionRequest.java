package pt.ua.tqs.omnicampus.fleet.api;

import java.util.List;

import jakarta.validation.constraints.NotBlank;

/** The damage the operator found inspecting a returned bike, as items of the client's price list (SCRUM-60). */
public record InspectionRequest(List<@NotBlank String> damage) {

    public InspectionRequest {
        damage = damage == null ? List.of() : List.copyOf(damage);
    }
}
