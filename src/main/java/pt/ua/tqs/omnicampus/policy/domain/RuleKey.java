package pt.ua.tqs.omnicampus.policy.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.UserGroup;

/**
 * The rules of use the client manager can change (BR-33), with the value each one accepts. The key is the name used by
 * the REST API and stored in the database; {@link #canonical(String)} validates a new value and returns it in the one
 * form the code reads.
 */
public enum RuleKey {

    MAX_SHORT_RESERVATION("max-short-reservation"),
    DEPOSIT("deposit"),
    OVERTIME_FINE_PER_BLOCK("overtime-fine-per-block"),
    TERMINAL_ALLOWED_CAPACITY("terminal-allowed-capacity"),
    PLAN_PRICE_MONTH("plan-price-month"),
    PLAN_PRICE_SEMESTER("plan-price-semester"),
    PLAN_PRICE_YEAR("plan-price-year"),
    SEMESTER_END("semester-end"),
    NO_SHOW_AMOUNT("no-show-amount"),
    NO_SHOW_FINE_FROM("no-show-fine-from"),
    NO_SHOW_WARN_FROM("no-show-warn-from"),
    NO_SHOW_WINDOW("no-show-window"),
    E_BIKE_GROUPS("e-bike-groups"),
    CARGO_BIKE_GROUPS("cargo-bike-groups"),
    ADAPTED_BIKE_GROUPS("adapted-bike-groups"),
    RENEWAL_WINDOW("renewal-window"),
    CONTEST_WINDOW("contest-window");

    /** No campus terminal has more than 50 docks, so a larger allowed capacity is a typo. */
    private static final int MAX_TERMINAL_CAPACITY = 50;

    private final String slug;

    RuleKey(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static RuleKey ofSlug(String slug) {
        return Arrays.stream(values()).filter(key -> key.slug.equals(slug)).findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("rule not found"));
    }

    /** Validates a new value of this rule and returns it in canonical form, or throws a validation exception. */
    public String canonical(String raw) {
        String value = raw == null ? "" : raw.trim();
        return switch (this) {
            case MAX_SHORT_RESERVATION -> positiveWholeNumber(value, "minutes");
            case DEPOSIT, OVERTIME_FINE_PER_BLOCK, NO_SHOW_AMOUNT, PLAN_PRICE_MONTH, PLAN_PRICE_SEMESTER,
                 PLAN_PRICE_YEAR -> money(value);
            case TERMINAL_ALLOWED_CAPACITY -> capacity(value);
            case NO_SHOW_FINE_FROM, NO_SHOW_WARN_FROM -> positiveWholeNumber(value, "no-shows");
            case NO_SHOW_WINDOW, RENEWAL_WINDOW, CONTEST_WINDOW -> positiveWholeNumber(value, "days");
            case SEMESTER_END -> date(value);
            case E_BIKE_GROUPS, CARGO_BIKE_GROUPS, ADAPTED_BIKE_GROUPS -> groups(value);
        };
    }

    private String positiveWholeNumber(String value, String unit) {
        try {
            long number = Long.parseLong(value);
            if (number <= 0) {
                throw new InvalidRuleValueException(slug + " must be greater than 0 " + unit);
            }
            return Long.toString(number);
        } catch (NumberFormatException e) {
            throw new InvalidRuleValueException(slug + " must be a whole number of " + unit);
        }
    }

    private String money(String value) {
        try {
            BigDecimal amount = new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY);
            if (amount.signum() < 0) {
                throw new InvalidRuleValueException(slug + " must be at least 0.00 EUR");
            }
            return amount.toPlainString();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new InvalidRuleValueException(slug + " must be an amount in EUR with two decimals");
        }
    }

    private String capacity(String value) {
        try {
            int capacity = Integer.parseInt(value);
            if (capacity < 1 || capacity > MAX_TERMINAL_CAPACITY) {
                throw new InvalidRuleValueException(slug + " must be between 1 and " + MAX_TERMINAL_CAPACITY);
            }
            return Integer.toString(capacity);
        } catch (NumberFormatException e) {
            throw new InvalidRuleValueException(slug + " must be a whole number");
        }
    }

    private String date(String value) {
        try {
            return LocalDate.parse(value).toString();
        } catch (DateTimeParseException e) {
            throw new InvalidRuleValueException(slug + " must be a date as yyyy-mm-dd");
        }
    }

    private String groups(String value) {
        List<String> names = Arrays.stream(value.split(","))
            .map(name -> name.trim().toUpperCase(Locale.ROOT))
            .filter(name -> !name.isEmpty())
            .toList();
        if (names.isEmpty()) {
            throw new InvalidRuleValueException(slug + " must name at least one user group");
        }
        try {
            return names.stream().map(name -> UserGroup.valueOf(name).name()).distinct().sorted()
                .collect(Collectors.joining(","));
        } catch (IllegalArgumentException e) {
            throw new InvalidRuleValueException(slug + " must name STUDENT or STAFF");
        }
    }
}
