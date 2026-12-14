package pt.ua.tqs.omnicampus.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;

/**
 * The OpenAPI description of the REST API, served at {@code /v3/api-docs} and browsed in Swagger UI (Product
 * Specification 5, SCRUM-21). Every endpoint takes the JWT as a bearer token, except those that say otherwise.
 */
@Configuration
public class OpenApiConfig {

    /** The name of the security scheme the operations refer to. */
    public static final String BEARER = "bearer-jwt";

    public static final String AUTH = "Authentication";
    public static final String TERMINALS = "Terminals";
    public static final String BIKES = "Bikes";
    public static final String RESERVATIONS = "Reservations";
    public static final String RIDES = "Rides";
    public static final String PLANS = "Rental plans";
    public static final String WAITING_LIST = "Waiting list";
    public static final String OFFERS = "Offers";
    public static final String FINES = "Fines";
    public static final String PAYMENTS = "Payments";
    public static final String TICKETS = "Maintenance tickets";
    public static final String OPERATOR = "Fleet monitoring";
    public static final String PRIORITY_CLAIMS = "Priority claims";
    public static final String RULES = "Rules of use";
    public static final String ACTIVITY = "Activity dashboard";
    public static final String ACCOUNTS = "Accounts";
    public static final String KPIS = "KPIs and metrics";

    @Bean
    public OpenAPI omniCampusOpenApi() {
        return new OpenAPI()
            .info(new Info()
                .title("OmniCampus API")
                .version("v1")
                .description("Shared bikes of the campus: terminals and bikes, reservations and rides, rental plans "
                    + "and their waiting list, fines and maintenance. Requests and responses are JSON; errors use "
                    + "Problem Details (RFC 9457). Log in with POST /api/auth/login and use the token it returns "
                    + "with Authorize."))
            .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT")
                .description("The token returned by registration or login")))
            .addSecurityItem(new SecurityRequirement().addList(BEARER))
            .tags(List.of(
                tag(AUTH, "Register with an institutional email, log in and log out (anonymous)"),
                tag(TERMINALS, "Terminals with their availability and free docks; operators register and "
                    + "deactivate them"),
                tag(BIKES, "The fleet: operators register bikes, change their state and relocate them"),
                tag(RESERVATIONS, "End users reserve a bike and see their reservations"),
                tag(RIDES, "End users start a ride, end it at a terminal and see their rides"),
                tag(PLANS, "End users subscribe to a rental plan and see their plans"),
                tag(WAITING_LIST, "The requests waiting for a plan bike, with their position"),
                tag(OFFERS, "End users accept or decline the plan bike offered to them, within its 48 hours"),
                tag(FINES, "End users see their fines and contest one they think is wrong; the client manager decides (BR-24)"),
                tag(PAYMENTS, "End users register their card and pay a fine with it; each charge carries an "
                    + "idempotency key, so a retry is never charged twice (BR-25)"),
                tag(TICKETS, "Operators open and assign maintenance tickets; technicians see their work list"),
                tag(OPERATOR, "The fleet dashboard, docks that are not charging and telemetry counters, for operators and "
                    + "technicians"),
                tag(PRIORITY_CLAIMS, "End users declare the criteria that give priority in the waiting list, and "
                    + "the client manager verifies or rejects them (BR-03)"),
                tag(RULES, "The client manager reads and changes the rules of use, and reads their audit trail "
                    + "(BR-33)"),
                tag(ACTIVITY, "The end user's own activity: current reservation or ride, plan or waiting request, "
                    + "past rides and money movements (BR-02)"),
                tag(ACCOUNTS, "The platform admin searches accounts, changes their role and enables or disables them; "
                    + "every change is recorded (BR-02)"),
                tag(KPIS, "The client manager follows the business KPIs and the technology metrics; computed from what "
                    + "the platform recorded (BR-34)")));
    }

    private static Tag tag(String name, String description) {
        return new Tag().name(name).description(description);
    }
}
