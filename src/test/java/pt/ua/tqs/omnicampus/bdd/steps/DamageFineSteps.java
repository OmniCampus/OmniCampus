package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.omnicampus.integration.RecordingPaymentGateway;
import tools.jackson.databind.JsonNode;

/**
 * Steps of SCRUM-60: the operator inspects the returned bike through the REST API and the user reads their fines and
 * plan. The plan steps of SCRUM-53 bring the plan to its close.
 */
public class DamageFineSteps {

    private final ApiSession api;
    private final FleetFixture fleet;
    private final RecordingPaymentGateway gateway;

    private String rideId;
    private String planId;
    private int inspectionStatus;
    private JsonNode inspection;

    public DamageFineSteps(ApiSession api, FleetFixture fleet, RecordingPaymentGateway gateway) {
        this.api = api;
        this.fleet = fleet;
        this.gateway = gateway;
    }

    @Given("I rode a short-use bike and docked it")
    public void iRodeAShortUseBikeAndDockedIt() {
        fleet.availableBike("Library");
        rideId = fleet.startMyRide();
        fleet.endMyRide("Engineering");
    }

    @When("the operator inspects the bike and finds no damage")
    public void theOperatorInspectsWithNoDamage() {
        inspect(List.of());
        assertThat(inspectionStatus).isEqualTo(200);
    }

    @When("the operator inspects the bike and finds {string}")
    public void theOperatorInspectsTheBikeAndFinds(String item) {
        inspect(List.of(item));
    }

    @When("the operator inspects the bike again and finds {string}")
    public void theOperatorInspectsTheBikeAgain(String item) {
        inspect(List.of(item));
    }

    @When("the operator activates the returned bike without inspecting it")
    public void theOperatorActivatesWithoutInspecting() {
        api.token(fleet.myToken());
        api.send("GET", "/api/plans", null);
        String bike = api.json().get(0).get("bikeId").asString();
        api.token(fleet.operatorToken());
        api.send("PATCH", "/api/bikes/" + bike + "/activate", null);
    }

    @Then("the activation is refused with {string}")
    public void theActivationIsRefusedWith(String message) {
        assertThat(api.status()).isEqualTo(409);
        assertThat(api.json().get("detail").asString()).isEqualTo(message);
    }

    @Then("I have a fine of {bigdecimal} EUR for my {word}, {string}, with the reason {string}")
    public void iHaveAFine(BigDecimal amount, String linkedTo, String status, String reason) {
        String link = "plan".equals(linkedTo) ? "planId" : "rideId";
        String id = "plan".equals(linkedTo) ? planId : rideId;
        assertThat(myFines()).anySatisfy(fine -> {
            assertThat(fine.get("type").asString()).isEqualTo("DAMAGE");
            assertThat(fine.get("amount").decimalValue()).isEqualByComparingTo(amount);
            assertThat(fine.get("status").asString()).isEqualTo(status);
            assertThat(fine.get("reason").asString()).isEqualTo(reason);
            assertThat(fine.get(link).asString()).isEqualTo(id);
        });
    }

    @Then("I can pay the {bigdecimal} EUR fine with my card")
    public void iCanPayTheFineWithMyCard(BigDecimal amount) {
        JsonNode fine = myFines().stream().filter(each -> each.get("status").asString().equals("UNPAID")
            && each.get("amount").decimalValue().compareTo(amount) == 0).findFirst().orElseThrow();
        assertThat(fine.get("payable").asBoolean()).isTrue();
        api.token(fleet.myToken());
        api.send("POST", "/api/fines/" + fine.get("id").asString() + "/payment", null);
        assertThat(api.status()).isEqualTo(200);
    }

    @Then("{bigdecimal} EUR of my deposit is refunded")
    public void ofMyDepositIsRefunded(BigDecimal amount) {
        assertThat(inspection.get("depositRefund").decimalValue()).isEqualByComparingTo(amount);
        assertThat(inspection.get("depositStatus").asString()).isEqualTo("REFUNDED");
        assertThat(gateway.refunds("refund-plan-" + planId + "-0")).singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo(amount));
    }

    @Then("my deposit is forfeited, with nothing refunded")
    public void myDepositIsForfeited() {
        assertThat(inspection.get("depositStatus").asString()).isEqualTo("FORFEITED");
        assertThat(gateway.refunds("refund-plan-" + planId + "-0")).isEmpty();
    }

    @Then("the inspection is refused with {string}")
    public void theInspectionIsRefusedWith(String message) {
        assertThat(inspectionStatus).isEqualTo(400);
        assertThat(inspection.get("detail").asString()).isEqualTo(message);
    }

    @Then("the inspection is refused because {string}")
    public void theInspectionIsRefusedBecause(String message) {
        assertThat(inspectionStatus).isEqualTo(409);
        assertThat(inspection.get("detail").asString()).isEqualTo(message);
    }

    @Then("I have {int} fine(s)")
    public void iHaveFines(int fines) {
        assertThat(myFines()).hasSize(fines);
    }

    @Then("I have no fine")
    public void iHaveNoFine() {
        assertThat(myFines()).isEmpty();
    }

    /** The operator inspects the bike of my plan, or the bike I rode. */
    private void inspect(List<String> damage) {
        String bike = fleet.bike();
        api.token(fleet.myToken());
        api.send("GET", "/api/plans", null);
        if (api.status() == 200 && !api.json().isEmpty()) {
            planId = api.json().get(0).get("id").asString();
            bike = api.json().get(0).get("bikeId").asString();
        }
        api.token(fleet.operatorToken());
        api.send("POST", "/api/bikes/" + bike + "/inspection", Map.of("damage", damage));
        inspectionStatus = api.status();
        inspection = api.json();
    }

    private List<JsonNode> myFines() {
        api.token(fleet.myToken());
        api.send("GET", "/api/fines", null);
        assertThat(api.status()).isEqualTo(200);
        List<JsonNode> fines = new ArrayList<>();
        api.json().forEach(fines::add);
        return fines;
    }
}
