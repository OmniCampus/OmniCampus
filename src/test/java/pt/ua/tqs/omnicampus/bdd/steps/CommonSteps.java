package pt.ua.tqs.omnicampus.bdd.steps;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;

public class CommonSteps {

    private final ApiSession api;

    public CommonSteps(ApiSession api) {
        this.api = api;
    }

    @Then("the response status is {int}")
    public void theResponseStatusIs(int expected) {
        assertThat(api.status()).isEqualTo(expected);
    }
}
