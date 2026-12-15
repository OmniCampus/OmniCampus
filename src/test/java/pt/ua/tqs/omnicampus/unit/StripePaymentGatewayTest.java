package pt.ua.tqs.omnicampus.unit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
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

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.GatewayResult;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.application.PaymentSettings;
import pt.ua.tqs.omnicampus.payments.application.RegisteredCard;
import pt.ua.tqs.omnicampus.payments.application.StripeSettings;
import pt.ua.tqs.omnicampus.payments.infrastructure.RetryingPaymentGateway;
import pt.ua.tqs.omnicampus.payments.infrastructure.StripePaymentGateway;

/** The Stripe adapter against a WireMock stub of the Stripe API (SCRUM-??, BR-25). */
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
    @DisplayName("A status reconciliation reissues the same idempotent request and returns its reference")
    void testStatus() {
        server.stubFor(post(urlEqualTo("/v1/payment_intents"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pi_1","object":"payment_intent","status":"succeeded","amount":11000,"currency":"eur"}
                    """)));

        GatewayResult result = gateway.status("cus_1", "pm_1", AMOUNT, "k-1");

        assertThat(result.outcome()).isEqualTo(ChargeOutcome.AUTHORISED);
        assertThat(result.reference()).isEqualTo("pi_1");
        server.verify(postRequestedFor(urlEqualTo("/v1/payment_intents"))
            .withHeader("Idempotency-Key", equalTo("k-1")));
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
    @DisplayName("Registering a card creates a Stripe customer and attaches the payment method")
    void testRegisterNewCard() {
        server.stubFor(post(urlEqualTo("/v1/customers"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"cus_1","object":"customer"}
                    """)));
        server.stubFor(post(urlEqualTo("/v1/payment_methods/pm_1/attach"))
            .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                .withBody("""
                    {"id":"pm_1","object":"payment_method","type":"card"}
                    """)));

        RegisteredCard card = gateway.registerCard("u-1", null, "pm_1");

        assertThat(card.customerId()).isEqualTo("cus_1");
        assertThat(card.paymentMethodId()).isEqualTo("pm_1");
        server.verify(postRequestedFor(urlEqualTo("/v1/payment_methods/pm_1/attach"))
            .withRequestBody(matching(".*customer=cus_1.*")));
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
}
