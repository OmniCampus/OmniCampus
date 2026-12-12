package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-75. "I" am the scenario's end user; the operator reads the tickets and the bikes. */
public class ProblemReportSteps {

    private static final String TERMINAL = "Library";

    private final ApiSession api;
    private final FleetFixture fleet;

    private JsonNode report;
    private final Map<String, String> ticketOf = new HashMap<>();

    public ProblemReportSteps(ApiSession api, FleetFixture fleet) {
        this.api = api;
        this.fleet = fleet;
    }

    @Given("an available bike at a terminal")
    public void anAvailableBikeAtATerminal() {
        fleet.availableBike(TERMINAL);
    }

    @Given("I am riding it")
    public void iAmRidingIt() {
        fleet.startMyRide();
    }

    @When("I report a {string} problem with it")
    public void iReportAProblemWithIt(String category) {
        report = report(fleet.myToken(), fleet.bike(), category);
    }

    @Then("a {string} ticket is opened for the bike")
    public void aTicketIsOpenedForTheBike(String severity) {
        assertThat(report.get("severity").asString()).isEqualTo(severity);
        assertThat(report.get("status").asString()).isEqualTo("OPEN");
        api.token(fleet.operatorToken());
        api.send("GET", "/api/tickets/" + report.get("ticketId").asString(), null);
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.json().get("bikeId").asString()).isEqualTo(fleet.bike());
        assertThat(api.json().get("severity").asString()).isEqualTo(severity);
    }

    @Then("the bike stays {string} until the ride ends, then is {string}")
    public void theBikeStaysUntilTheRideEnds(String during, String after) {
        assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString()).isEqualTo(during);
        fleet.endMyRide(TERMINAL);
        assertThat(fleet.bikeAsOperator(fleet.bike()).get("state").asString()).isEqualTo(after);
    }

    @Given("I reported a {string} problem and a {string} problem")
    public void iReportedTwoProblems(String first, String second) {
        for (String category : new String[] {first, second}) {
            ticketOf.put(category, report(fleet.myToken(), fleet.availableBike(TERMINAL), category)
                .get("ticketId").asString());
        }
    }

    @Given("the operator assigned the ticket of the {string} problem to a technician")
    public void theOperatorAssignedTheTicket(String category) {
        AppUser technician = fleet.newUser(Role.TECHNICIAN, "Bruno Matias");
        api.token(fleet.operatorToken());
        api.send("PATCH", "/api/tickets/" + ticketOf.get(category) + "/assignee",
            Map.of("technicianId", technician.getId()));
        assertThat(api.status()).isEqualTo(200);
    }

    @Given("another user reported a problem")
    public void anotherUserReportedAProblem() {
        String other = fleet.tokenFor(fleet.newEndUser(), Role.END_USER);
        report(other, fleet.availableBike(TERMINAL), "OTHER");
    }

    @When("I list my problem reports")
    public void iListMyProblemReports() {
        api.token(fleet.myToken());
        api.send("GET", "/api/me/problem-reports", null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("I see {string} as {string} and {string} as {string}, and no other report")
    public void iSeeMyReports(String first, String firstStatus, String second, String secondStatus) {
        Map<String, String> seen = new HashMap<>();
        api.json().forEach(r -> seen.put(r.get("category").asString(), r.get("status").asString()));
        assertThat(seen).containsExactlyInAnyOrderEntriesOf(Map.of(first, firstStatus, second, secondStatus));
    }

    @Given("another user is riding it")
    public void anotherUserIsRidingIt() {
        api.token(fleet.tokenFor(fleet.newEndUser(), Role.END_USER));
        api.send("POST", "/api/rides", Map.of("bikeId", fleet.bike()));
        assertThat(api.status()).as("ride started").isEqualTo(201);
    }

    @Given("another user reported a {string} problem with it")
    public void anotherUserReportedAProblemWithIt(String category) {
        report(fleet.tokenFor(fleet.newEndUser(), Role.END_USER), fleet.bike(), category);
    }

    @Given("I have {int} open safety reports")
    public void iHaveOpenSafetyReports(int count) {
        for (int i = 0; i < count; i++) {
            report(fleet.myToken(), fleet.availableBike(TERMINAL), "BRAKES");
        }
    }

    @When("I try to report a {string} problem with it")
    public void iTryToReportAProblemWithIt(String category) {
        send(fleet.myToken(), fleet.bike(), category);
    }

    @Then("my report is refused with {string}")
    public void myReportIsRefusedWith(String reason) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo(reason);
    }

    private void send(String token, String bikeId, String category) {
        api.token(token);
        api.send("POST", "/api/me/problem-reports", Map.of("bikeId", bikeId, "category", category,
            "description", "noticed in the scenario"));
    }

    private JsonNode report(String token, String bikeId, String category) {
        send(token, bikeId, category);
        assertThat(api.status()).as("problem reported").isEqualTo(201);
        return api.json();
    }
}
