package pt.ua.tqs.omnicampus.payments.infrastructure;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.SocketTimeoutException;
import java.util.Set;

import com.stripe.StripeClient;
import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.CardException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.Customer;
import com.stripe.model.PaymentIntent;
import com.stripe.model.PaymentMethod;
import com.stripe.model.Refund;
import com.stripe.net.RequestOptions;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.PaymentMethodAttachParams;
import com.stripe.param.PaymentMethodCreateParams;
import com.stripe.param.RefundCreateParams;

import pt.ua.tqs.omnicampus.payments.application.ChargeOutcome;
import pt.ua.tqs.omnicampus.payments.application.GatewayResult;
import pt.ua.tqs.omnicampus.payments.application.PaymentGateway;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayException;
import pt.ua.tqs.omnicampus.payments.application.PaymentGatewayTimeoutException;
import pt.ua.tqs.omnicampus.payments.application.RegisteredCard;
import pt.ua.tqs.omnicampus.payments.application.StripeSettings;

/**
 * The Stripe adapter behind the payment port (architecture D2): PaymentIntents for charges and Refunds for returns,
 * every create call carrying the idempotency key. It uses the Stripe test-mode keys and never sees card numbers from
 * users: the SPA tokenises the card and sends a PaymentMethod id.
 */
public final class StripePaymentGateway implements PaymentGateway {

    private static final Set<String> DECLINED_CODES = Set.of("card_declined", "expired_card", "incorrect_cvc",
        "insufficient_funds", "processing_error", "incorrect_number");

    private final StripeClient client;

    public StripePaymentGateway(StripeSettings settings) {
        if (settings.secretKey() == null || settings.secretKey().isBlank()) {
            throw new IllegalStateException("STRIPE_SECRET_KEY is required when the payment provider is stripe");
        }
        this.client = StripeClient.builder()
            .setApiKey(settings.secretKey())
            .setApiBase(settings.apiBase())
            .setMaxNetworkRetries(0)
            .build();
    }

    @Override
    public RegisteredCard registerCard(String userId, String customerId, String cardToken) {
        if (!cardToken.startsWith("pm_") && !"tok_demo".equals(cardToken)) {
            throw new PaymentGatewayException("invalid payment method");
        }
        try {
            String customer = customerId;
            if (customer == null || customer.isBlank()) {
                Customer created = client.customers().create(CustomerCreateParams.builder()
                    .putMetadata("user_id", userId)
                    .build(), options("customer-" + userId));
                customer = created.getId();
            }
            String paymentMethod = cardToken;
            if (!paymentMethod.startsWith("pm_")) {
                // shortcut: only the demo seeder's tok_demo reaches this path; create Stripe's test Visa, remove when demo uses a pm_
                PaymentMethod created = client.paymentMethods().create(PaymentMethodCreateParams.builder()
                    .setType(PaymentMethodCreateParams.Type.CARD)
                    .setCard(PaymentMethodCreateParams.CardDetails.builder()
                        .setNumber("4242424242424242")
                        .setExpMonth(12L)
                        .setExpYear(2034L)
                        .setCvc("123")
                        .build())
                    .build());
                paymentMethod = created.getId();
            }
            client.paymentMethods().attach(paymentMethod, PaymentMethodAttachParams.builder()
                .setCustomer(customer)
                .build());
            return new RegisteredCard(customer, paymentMethod);
        } catch (StripeException e) {
            throw failure(e);
        }
    }

    @Override
    public GatewayResult charge(String customerId, String cardToken, BigDecimal amount, String idempotencyKey) {
        try {
            PaymentIntent intent = client.paymentIntents().create(intentParams(customerId, cardToken, amount),
                options(idempotencyKey));
            return intentResult(intent);
        } catch (StripeException e) {
            if (isDeclined(e)) {
                return new GatewayResult(ChargeOutcome.DECLINED, null);
            }
            throw failure(e);
        }
    }

    @Override
    public GatewayResult status(String customerId, String cardToken, BigDecimal amount, String idempotencyKey) {
        return charge(customerId, cardToken, amount, idempotencyKey);
    }

    @Override
    public GatewayResult refund(String chargeReference, String cardToken, BigDecimal amount, String idempotencyKey) {
        if (chargeReference == null || chargeReference.isBlank()) {
            throw new PaymentGatewayException("no authorised charge reference to refund");
        }
        try {
            Refund refund = client.refunds().create(RefundCreateParams.builder()
                .setPaymentIntent(chargeReference)
                .setAmount(cents(amount))
                .build(), options(idempotencyKey));
            return refundResult(refund);
        } catch (StripeException e) {
            if (isDeclined(e)) {
                return new GatewayResult(ChargeOutcome.DECLINED, null);
            }
            throw failure(e);
        }
    }

    @Override
    public GatewayResult statusRefund(String chargeReference, String cardToken, BigDecimal amount,
                                      String idempotencyKey) {
        return refund(chargeReference, cardToken, amount, idempotencyKey);
    }

    private PaymentIntentCreateParams intentParams(String customerId, String cardToken, BigDecimal amount) {
        PaymentIntentCreateParams.Builder builder = PaymentIntentCreateParams.builder()
            .setAmount(cents(amount))
            .setCurrency("eur")
            .setPaymentMethod(cardToken)
            .setConfirm(true)
            .setOffSession(true);
        if (customerId != null && !customerId.isBlank()) {
            builder.setCustomer(customerId);
        }
        return builder.build();
    }

    private static long cents(BigDecimal amount) {
        return amount.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact();
    }

    private static GatewayResult intentResult(PaymentIntent intent) {
        String status = intent.getStatus() == null ? "" : intent.getStatus();
        return switch (status) {
            case "succeeded" -> new GatewayResult(ChargeOutcome.AUTHORISED, intent.getId());
            case "processing" -> new GatewayResult(ChargeOutcome.PENDING, intent.getId());
            case "requires_payment_method", "canceled" -> new GatewayResult(ChargeOutcome.DECLINED, null);
            case "requires_action" -> throw new PaymentGatewayException("card requires additional authentication");
            default -> new GatewayResult(ChargeOutcome.PENDING, intent.getId());
        };
    }

    private static GatewayResult refundResult(Refund refund) {
        String status = refund.getStatus() == null ? "" : refund.getStatus();
        return switch (status) {
            case "succeeded" -> new GatewayResult(ChargeOutcome.AUTHORISED, refund.getId());
            case "pending", "requires_action" -> new GatewayResult(ChargeOutcome.PENDING, refund.getId());
            case "failed", "canceled" -> new GatewayResult(ChargeOutcome.DECLINED, refund.getId());
            default -> new GatewayResult(ChargeOutcome.PENDING, refund.getId());
        };
    }

    private static RequestOptions options(String idempotencyKey) {
        return RequestOptions.builder()
            .setIdempotencyKey(idempotencyKey)
            .setMaxNetworkRetries(0)
            .build();
    }

    private static PaymentGatewayException failure(StripeException e) {
        if (e instanceof ApiConnectionException && isTimeout(e)) {
            return new PaymentGatewayTimeoutException();
        }
        return new PaymentGatewayException("payment gateway call failed", e);
    }

    private static boolean isDeclined(StripeException e) {
        if (e instanceof CardException) {
            return true;
        }
        return e instanceof InvalidRequestException && e.getCode() != null && DECLINED_CODES.contains(e.getCode());
    }

    private static boolean isTimeout(StripeException e) {
        Throwable cause = e.getCause();
        while (cause != null) {
            if (cause instanceof SocketTimeoutException) {
                return true;
            }
            cause = cause.getCause();
        }
        return e.getMessage() != null && e.getMessage().toLowerCase().contains("timed out");
    }
}
