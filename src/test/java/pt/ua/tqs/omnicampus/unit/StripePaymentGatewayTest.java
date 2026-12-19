package pt.ua.tqs.omnicampus.unit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.GatewayResult;
import pt.ua.tqs.omnicampus.payments.application.PaymentCardRefusedException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayIdempotencyException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.application.PaymentSettings;
import pt.ua.tqs.omnicampus.payments.application.RegisteredCard;
import pt.ua.tqs.omnicampus.payments.application.StripeSettings;
import pt.ua.tqs.omnicampus.payments.infrastructure.RetryingPaymentGateway;
import pt.ua.tqs.omnicampus.payments.infrastructure.StripePaymentGateway;

/** The Stripe adapter against a WireMock stub of the Stripe API (BR-25). */
class StripePaymentGatewayTest {

    private static final BigDecimal AMOUNT = new BigDecimal("110.00");

    private WireMockServer server;
    private StripePaymentGateway gateway;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.start();
        StripeSettings settings = new StripeSettings("sk_test_123", "",
            "http://localhost:" + server.port());
        gateway = new StripePaymentGateway(settings);
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    @DisplayName("A charge creates and confirms a PaymentIntent in EUR cents with the idempotency key")
    void testChargeAuthorised() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pi_1","object":"payment_intent","status":"succeeded","amount":11000,"currency":"eur"}
                    """)));

        GatewayResult result = gateway.charge("cus_1", "pm_1", AMOUNT, "plan-p-1-0");

        assertThat(result.outcome()).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(result.reference()).isEqualTo("pi_1");
        server.verify(postRequestedFor(urlEqualTo("/v1/payment_intents"))
            .withHeader("Idempotency-Key", equalTo("plan-p-1-0"))
            .withHeader("Authorization", matching("Bearer sk_test_123"))
            .withRequestBody(matching(".*amount=11000.*"))
            .withRequestBody(matching(".*currency=eur.*"))
            .withRequestBody(matching(".*customer=cus_1.*"))
            .withRequestBody(matching(".*payment_method=pm_1.*"))
            .withRequestBody(matching(".*confirm=true.*"))
            .withRequestBody(matching(".*off_session=true.*")));
    }

    @Test
    @DisplayName("A declined card answers DECLINED instead of an exception")
    void testChargeDeclined() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(402).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"error":{"type":"card_error","code":"card_declined","message":"Your card was declined."}}
                    """)));

        assertThat(gateway.charge("cus_1", "pm_1", AMOUNT, "k-1").outcome())
            .isEqualTo(ChargeOutcome.DECLINED);
    }

    @Test
    @DisplayName("Without a stored reference, status resends the same idempotent request and returns its reference")
    void testStatus() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pi_1","object":"payment_intent","status":"succeeded","amount":11000,"currency":"eur"}
                    """)));

        GatewayResult result = gateway.status("cus_1", "pm_1", AMOUNT, "k-1", null);

        assertThat(result.outcome()).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(result.reference()).isEqualTo("pi_1");
        server.verify(postRequestedFor(urlEqualTo("/v1/payment_intents"))
            .withHeader("Idempotency-Key", equalTo("k-1")));
    }

    @Test
    @DisplayName("status retrieves the stored PaymentIntent by its reference instead of creating one")
    void testStatusByReference() {
        server.stubFor(get(urlEqualTo("/v1/payment_intents/pi_1"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pi_1","object":"payment_intent","status":"succeeded","amount":11000,"currency":"eur"}
                    """)));

        GatewayResult result = gateway.status("cus_1", "pm_1", AMOUNT, "k-1", "pi_1");

        assertThat(result.outcome()).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(result.reference()).isEqualTo("pi_1");
        server.verify(getRequestedFor(urlEqualTo("/v1/payment_intents/pi_1")));
        server.verify(0, postRequestedFor(urlEqualTo("/v1/payment_intents")));
    }

    @Test
    @DisplayName("A processing PaymentIntent is pending until the next query")
    void testStatusPending() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pi_2","object":"payment_intent","status":"processing","amount":11000,"currency":"eur"}
                    """)));

        GatewayResult result = gateway.charge("cus_1", "pm_1", AMOUNT, "k-2");

        assertThat(result.outcome()).isEqualTo(ChargeOutcome.PENDING);
        assertThat(result.reference()).isEqualTo("pi_2");
    }

    @Test
    @DisplayName("A refund uses the original PaymentIntent reference and the refund idempotency key")
    void testRefund() {
        server.stubFor(post(urlEqualTo("/v1/refunds"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"re_1","object":"refund","status":"succeeded","amount":5000,"currency":"eur"}
                    """)));

        GatewayResult result = gateway.refund("pi_1", null, new BigDecimal("50.00"), "refund-plan-p-1-0");

        assertThat(result.outcome()).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(result.reference()).isEqualTo("re_1");
        server.verify(postRequestedFor(urlEqualTo("/v1/refunds"))
            .withHeader("Idempotency-Key", equalTo("refund-plan-p-1-0"))
            .withRequestBody(matching(".*payment_intent=pi_1.*"))
            .withRequestBody(matching(".*amount=5000.*")));
    }

    @Test
    @DisplayName("A refund without a PaymentIntent reference fails before calling Stripe")
    void testRefundWithoutReference() {
        assertThatThrownBy(() -> gateway.refund(null, "pm_1", AMOUNT, "r-1"))
            .isInstanceOf(PaymentGatewayException.class);
        server.verify(0, postRequestedFor(urlEqualTo("/v1/refunds")));
    }

    @Test
    @DisplayName("Registering a card creates a Stripe customer and stores the id the attach returns")
    void testRegisterNewCard() {
        server.stubFor(post(urlEqualTo("/v1/customers"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"cus_1","object":"customer"}
                    """)));
        server.stubFor(post(urlEqualTo("/v1/payment_methods/pm_1/attach"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pm_attached_1","object":"payment_method","type":"card"}
                    """)));

        RegisteredCard card = gateway.registerCard("u-1", null, "pm_1");

        assertThat(card.customerId()).isEqualTo("cus_1");
        assertThat(card.paymentMethodId()).isEqualTo("pm_attached_1");
        server.verify(postRequestedFor(urlEqualTo("/v1/payment_methods/pm_1/attach"))
            .withRequestBody(matching(".*customer=cus_1.*")));
        server.verify(0, postRequestedFor(urlEqualTo("/v1/payment_methods")));
    }

    @Test
    @DisplayName("Replacing a card reuses the user's existing Stripe customer")
    void testRegisterWithExistingCustomer() {
        server.stubFor(post(urlEqualTo("/v1/payment_methods/pm_2/attach"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pm_2","object":"payment_method","type":"card"}
                    """)));

        RegisteredCard card = gateway.registerCard("u-1", "cus_1", "pm_2");

        assertThat(card.customerId()).isEqualTo("cus_1");
        assertThat(card.paymentMethodId()).isEqualTo("pm_2");
        server.verify(0, postRequestedFor(urlEqualTo("/v1/customers")));
    }

    @Test
    @DisplayName("A non-Stripe token other than the demo card is refused before calling Stripe")
    void testInvalidCardToken() {
        assertThatThrownBy(() -> gateway.registerCard("u-1", null, "tok_visa"))
            .isInstanceOf(PaymentGatewayException.class)
            .hasMessage("invalid payment method");
        server.verify(0, postRequestedFor(urlEqualTo("/v1/customers")));
    }

    @Test
    @DisplayName("Starting the Stripe adapter without a secret key fails fast")
    void testMissingSecretKey() {
        assertThatThrownBy(() -> new StripePaymentGateway(new StripeSettings("", "", "http://localhost")))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("STRIPE_SECRET_KEY");
    }

    @Test
    @DisplayName("A gateway failure that did not take the charge is reported as PaymentGatewayException")
    void testServerError() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(500).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"error":{"type":"api_error","message":"boom"}}
                    """)));

        assertThatThrownBy(() -> gateway.charge("cus_1", "pm_1", AMOUNT, "k-1"))
            .isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("A call that exceeds the port deadline gets no answer")
    void testTimeout() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withFixedDelay(500)
                .withBody("""
                    {"id":"pi_1","object":"payment_intent","status":"succeeded","amount":11000,"currency":"eur"}
                    """)));

        RetryingPaymentGateway retrying = new RetryingPaymentGateway(gateway,
            new PaymentSettings(Duration.ofMillis(50), 1));

        assertThatThrownBy(() -> retrying.charge("cus_1", "pm_1", AMOUNT, "k-1"))
            .isInstanceOf(PaymentGatewayTimeoutException.class);
    }

    @Test
    @DisplayName("The demo token attaches Stripe's test PaymentMethod pm_card_visa and stores the returned id")
    void testRegisterDemoCard() {
        server.stubFor(post(urlEqualTo("/v1/customers"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"cus_1","object":"customer"}
                    """)));
        server.stubFor(post(urlEqualTo("/v1/payment_methods/pm_card_visa/attach"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pm_demo","object":"payment_method","type":"card"}
                    """)));

        RegisteredCard card = gateway.registerCard("u-1", null, "tok_demo");

        assertThat(card.customerId()).isEqualTo("cus_1");
        assertThat(card.paymentMethodId()).isEqualTo("pm_demo");
        server.verify(postRequestedFor(urlEqualTo("/v1/payment_methods/pm_card_visa/attach"))
            .withRequestBody(matching(".*customer=cus_1.*")));
        server.verify(0, postRequestedFor(urlEqualTo("/v1/payment_methods")));
    }

    @Test
    @DisplayName("A Stripe error while registering a card is a gateway failure")
    void testRegisterGatewayFailure() {
        server.stubFor(post(urlEqualTo("/v1/customers"))
            .willReturn(aResponse().withStatus(500).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"error":{"type":"api_error","message":"boom"}}
                    """)));

        assertThatThrownBy(() -> gateway.registerCard("u-1", null, "pm_1"))
            .isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("A refund with a blank charge reference is refused before calling Stripe")
    void testRefundBlankReference() {
        assertThatThrownBy(() -> gateway.refund(" ", null, AMOUNT, "r-1"))
            .isInstanceOf(PaymentGatewayException.class)
            .hasMessage("no authorised charge reference to refund");
        server.verify(0, postRequestedFor(urlEqualTo("/v1/refunds")));
    }

    @Test
    @DisplayName("A charge without a customer sends the PaymentMethod without a customer field")
    void testChargeWithoutCustomer() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pi_1","object":"payment_intent","status":"succeeded","amount":11000,"currency":"eur"}
                    """)));

        assertThat(gateway.charge(null, "pm_1", AMOUNT, "k-1").outcome())
            .isEqualTo(ChargeOutcome.AUTHORISED);
        server.verify(postRequestedFor(urlEqualTo("/v1/payment_intents"))
            .withRequestBody(matching("^(?!.*customer=).*$")));
    }

    @ParameterizedTest
    @CsvSource({
        "succeeded,AUTHORISED",
        "processing,PENDING",
        "requires_payment_method,DECLINED",
        "canceled,DECLINED",
        "unexpected,PENDING"
    })
    @DisplayName("Every PaymentIntent status maps to the port outcome")
    void testIntentStatuses(String stripeStatus, ChargeOutcome expected) {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("{\"id\":\"pi_1\",\"object\":\"payment_intent\",\"status\":\"%s\"}"
                    .formatted(stripeStatus))));

        assertThat(gateway.charge("cus_1", "pm_1", AMOUNT, "k-" + stripeStatus).outcome())
            .isEqualTo(expected);
    }

    @Test
    @DisplayName("A PaymentIntent without a status is pending")
    void testIntentWithoutStatus() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pi_1","object":"payment_intent","amount":11000,"currency":"eur"}
                    """)));

        assertThat(gateway.charge("cus_1", "pm_1", AMOUNT, "k-no-status").outcome())
            .isEqualTo(ChargeOutcome.PENDING);
    }

    @Test
    @DisplayName("A PaymentIntent that needs authentication fails with a gateway error")
    void testIntentRequiresAction() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pi_1","object":"payment_intent","status":"requires_action","amount":11000,"currency":"eur"}
                    """)));

        assertThatThrownBy(() -> gateway.charge("cus_1", "pm_1", AMOUNT, "k-action"))
            .isInstanceOf(PaymentGatewayException.class)
            .hasMessage("card requires additional authentication");
    }

    @Test
    @DisplayName("An invalid_request_error with a decline code is mapped to DECLINED")
    void testInvalidRequestDecline() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"error":{"type":"invalid_request_error","code":"card_declined","message":"declined"}}
                    """)));

        assertThat(gateway.charge("cus_1", "pm_1", AMOUNT, "k-invalid").outcome())
            .isEqualTo(ChargeOutcome.DECLINED);
    }

    @ParameterizedTest
    @CsvSource({
        "succeeded,AUTHORISED",
        "pending,PENDING",
        "requires_action,PENDING",
        "failed,DECLINED",
        "canceled,DECLINED",
        "unexpected,PENDING"
    })
    @DisplayName("Every Refund status maps to the port outcome")
    void testRefundStatuses(String stripeStatus, ChargeOutcome expected) {
        server.stubFor(post(urlEqualTo("/v1/refunds"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("{\"id\":\"re_1\",\"object\":\"refund\",\"status\":\"%s\"}"
                    .formatted(stripeStatus))));

        assertThat(gateway.refund("pi_1", null, AMOUNT, "r-" + stripeStatus).outcome())
            .isEqualTo(expected);
    }

    @Test
    @DisplayName("A declined refund is DECLINED, and a refund gateway error is a PaymentGatewayException")
    void testRefundFailures() {
        server.stubFor(post(urlEqualTo("/v1/refunds"))
            .willReturn(aResponse().withStatus(402).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"error":{"type":"card_error","code":"card_declined","message":"declined"}}
                    """)));
        assertThat(gateway.refund("pi_1", null, AMOUNT, "r-declined").outcome())
            .isEqualTo(ChargeOutcome.DECLINED);

        server.resetAll();
        server.stubFor(post(urlEqualTo("/v1/refunds"))
            .willReturn(aResponse().withStatus(500).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"error":{"type":"api_error","message":"boom"}}
                    """)));
        assertThatThrownBy(() -> gateway.refund("pi_1", null, AMOUNT, "r-error"))
            .isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("Without a stored reference, statusRefund resends the same refund request under the same key")
    void testStatusRefund() {
        server.stubFor(post(urlEqualTo("/v1/refunds"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"re_1","object":"refund","status":"succeeded"}
                    """)));

        GatewayResult result = gateway.statusRefund("pi_1", null, AMOUNT, "r-status", null);

        assertThat(result.outcome()).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(result.reference()).isEqualTo("re_1");
        server.verify(postRequestedFor(urlEqualTo("/v1/refunds"))
            .withHeader("Idempotency-Key", equalTo("r-status")));
    }

    @Test
    @DisplayName("statusRefund retrieves the stored refund by its reference instead of creating another")
    void testStatusRefundByReference() {
        server.stubFor(get(urlEqualTo("/v1/refunds/re_1"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"re_1","object":"refund","status":"succeeded"}
                    """)));

        GatewayResult result = gateway.statusRefund("pi_1", null, AMOUNT, "r-status", "re_1");

        assertThat(result.outcome()).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(result.reference()).isEqualTo("re_1");
        server.verify(getRequestedFor(urlEqualTo("/v1/refunds/re_1")));
        server.verify(0, postRequestedFor(urlEqualTo("/v1/refunds")));
    }

    @Test
    @DisplayName("Stripe's idempotency error is mapped explicitly, not as a decline or a plain failure")
    void testIdempotencyError() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"error":{"type":"idempotency_error","message":"key reused with other parameters"}}
                    """)));

        assertThatThrownBy(() -> gateway.charge("cus_1", "pm_1", AMOUNT, "k-conflict"))
            .isInstanceOf(PaymentGatewayIdempotencyException.class)
            .isInstanceOf(PaymentGatewayException.class);
    }

    private void attachAnswers(int status, String error) {
        server.stubFor(post(urlEqualTo("/v1/payment_methods/pm_1/attach"))
            .willReturn(aResponse().withStatus(status).withHeader("Content-Type", "application/json")
                .withBody("{\"error\":" + error + "}")));
    }

    @Test
    @DisplayName("A card the bank declines when it is registered is refused as \"card declined\"")
    void testRegisterDeclinedCard() {
        attachAnswers(402, """
            {"type":"card_error","code":"card_declined","message":"Your card was declined."}
            """);

        assertThatThrownBy(() -> gateway.registerCard("u-1", "cus_1", "pm_1"))
            .isInstanceOf(PaymentCardRefusedException.class)
            .hasMessage("card declined");
    }

    @Test
    @DisplayName("A payment method Stripe does not know is refused as \"invalid payment method\"")
    void testRegisterUnknownPaymentMethod() {
        attachAnswers(404, """
            {"type":"invalid_request_error","code":"resource_missing","param":"payment_method",
             "message":"No such PaymentMethod: 'pm_1'"}
            """);

        assertThatThrownBy(() -> gateway.registerCard("u-1", "cus_1", "pm_1"))
            .isInstanceOf(PaymentCardRefusedException.class)
            .hasMessage("invalid payment method");
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "500 | {\"type\":\"api_error\",\"message\":\"boom\"}",
        "401 | {\"type\":\"invalid_request_error\",\"message\":\"Invalid API Key provided\"}",
        "404 | {\"type\":\"invalid_request_error\",\"code\":\"resource_missing\",\"param\":\"customer\",\"message\":\"No such customer\"}",
        "400 | {\"type\":\"invalid_request_error\",\"param\":\"expand\",\"message\":\"This property cannot be expanded\"}",
        "400 | {\"type\":\"invalid_request_error\",\"message\":\"Invalid request\"}"
    })
    @DisplayName("A failure that is not about the card is a gateway failure, not a refused card")
    void testRegisterGatewayFailure(int status, String error) {
        attachAnswers(status, error);

        assertThatThrownBy(() -> gateway.registerCard("u-1", "cus_1", "pm_1"))
            .isInstanceOf(PaymentGatewayException.class)
            .isNotInstanceOf(PaymentCardRefusedException.class);
    }
}
