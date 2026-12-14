package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.integration.RecordingPaymentGateway;
import pt.ua.tqs.omnicampus.payments.application.PaymentAttempts;
import tools.jackson.databind.JsonNode;

/** Steps of SCRUM-63: the user contests a fine and the client manager decides on it (BR-24), through the API. */
public class ContestFineSteps {

    private final ApiSession api;
    private final FleetFixture fleet;
    private final MutableClock clock;
    private final Fines fines;
    private final WaitingListSteps unpaid;
    private final RecordingPaymentGateway gateway;

    public ContestFineSteps(ApiSession api, FleetFixture fleet, MutableClock clock, Fines fines,
                            WaitingListSteps unpaid, RecordingPaymentGateway gateway) {
        this.api = api;
        this.fleet = fleet;
        this.clock = clock;
        this.fines = fines;
        this.unpaid = unpaid;
        this.gateway = gateway;
    }

    @After("@SCRUM-63")
    public void resetTheClock() {
        clock.reset();
    }

    @Given("I was fined {int} days ago")
    public void iWasFinedDaysAgo(int days) {
        unpaid.iHaveAnUnpaidFine();
        // Seven days to the second after the fine is still in time (BR-24).
        clock.set(Instant.parse(myFine().get("createdAt").asString()).plus(Duration.ofDays(days)));
    }

    @When("I contest the fine with the reason {string}")
    public void iContestTheFine(String reason) {
        String fineId = myFine().get("id").asString();
        api.send("POST", "/api/fines/" + fineId + "/contest", Map.of("reason", reason));
    }

    @Then("my contest is {string}")
    public void myContestIs(String status) {
        assertThat(api.status()).isEqualTo(200);
        assertThat(myFine().get("contest").get("status").asString()).isEqualTo(status);
    }

    @Then("the contest is rejected with the message {string}")
    public void theContestIsRejectedWithTheMessage(String message) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.contentType()).startsWith("application/problem+json");
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
        assertThat(myFine().get("contest").isNull()).isTrue();
    }

    @Then("I can start a ride while it is under review")
    public void iCanStartARideWhileItIsUnderReview() {
        assertThat(myFine().get("status").asString()).isEqualTo("CONTESTED");
        fleet.availableBike("Library");
        fleet.startMyRide();
    }

    @Given("I have contested an unpaid fine")
    public void iHaveContestedAnUnpaidFine() {
        unpaid.iHaveAnUnpaidFine();
        iContestTheFine("the dock was full");
        myContestIs("PENDING");
    }

    @Given("I have contested a paid fine")
    public void iHaveContestedAPaidFine() {
        unpaid.iHaveAnUnpaidFine();
        api.send("PUT", "/api/me/payment-card", Map.of("cardToken", "tok_visa"));
        assertThat(api.status()).isEqualTo(204);
        api.send("POST", "/api/fines/" + myFine().get("id").asString() + "/payment", null);
        assertThat(api.status()).as("fine paid").isEqualTo(200);
        iContestTheFine("the dock was full");
        myContestIs("PENDING");
    }

    @When("the client manager accepts it with the reply {string}")
    public void theClientManagerAcceptsIt(String reply) {
        decide(true, reply);
    }

    @When("the client manager rejects it with the reply {string}")
    public void theClientManagerRejectsIt(String reply) {
        decide(false, reply);
    }

    @Then("I can read the reply {string}")
    public void iCanReadTheReply(String reply) {
        assertThat(myFine().get("contest").get("reply").asString()).isEqualTo(reply);
    }

    @Then("its amount is refunded to my card")
    public void itsAmountIsRefundedToMyCard() {
        JsonNode fine = myFine();
        assertThat(gateway.refunds(PaymentAttempts.fineRefundKey(fine.get("id").asString(), 0))).singleElement()
            .satisfies(refund -> assertThat(refund.amount())
                .isEqualByComparingTo(fine.get("amount").decimalValue()));
    }

    private void decide(boolean accepted, String reply) {
        String fineId = myFine().get("id").asString();
        api.token(fleet.tokenFor(fleet.newUser(Role.CLIENT_MANAGER, "Manager").getEmail(), Role.CLIENT_MANAGER));
        api.send("GET", "/api/fines/contests", null);
        assertThat(api.json().valueStream().map(fine -> fine.get("id").asString())).contains(fineId);
        api.send("POST", "/api/fines/" + fineId + "/contest/decision", Map.of("accepted", accepted, "reply", reply));
        assertThat(api.status()).as("contest decided").isEqualTo(200);
    }

    private JsonNode myFine() {
        return fines.ofTheUser().get(0);
    }
}
