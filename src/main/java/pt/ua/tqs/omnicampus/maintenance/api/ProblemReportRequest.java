package pt.ua.tqs.omnicampus.maintenance.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import pt.ua.tqs.omnicampus.maintenance.domain.ProblemCategory;

/** A problem an end user reports with a bike (SCRUM-75): its category and, optionally, what they saw. */
public record ProblemReportRequest(@NotBlank String bikeId, @NotNull ProblemCategory category,
                                   @Size(max = 500) String description) {
}
