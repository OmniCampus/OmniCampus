package pt.ua.tqs.omnicampus.policy.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.omnicampus.domain.BikeType;
import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.UserGroup;
import pt.ua.tqs.omnicampus.payments.application.FineRules;
import pt.ua.tqs.omnicampus.payments.domain.NoShowFine;
import pt.ua.tqs.omnicampus.payments.domain.OvertimeFine;
import pt.ua.tqs.omnicampus.plans.application.PlanRules;
import pt.ua.tqs.omnicampus.plans.domain.AcademicCalendar;
import pt.ua.tqs.omnicampus.plans.domain.PlanType;
import pt.ua.tqs.omnicampus.policy.api.RuleChangeResponse;
import pt.ua.tqs.omnicampus.policy.api.RuleResponse;
import pt.ua.tqs.omnicampus.policy.domain.RuleChange;
import pt.ua.tqs.omnicampus.policy.domain.RuleKey;
import pt.ua.tqs.omnicampus.policy.domain.RuleOverride;
import pt.ua.tqs.omnicampus.policy.infrastructure.RuleChangeRepository;
import pt.ua.tqs.omnicampus.policy.infrastructure.RuleOverrideRepository;
import pt.ua.tqs.omnicampus.service.ReservationRules;
import pt.ua.tqs.omnicampus.service.UserService;

/**
 * The rules of use (BR-33): one place where the other modules read the values of the client's policy, the defaults
 * from configuration when the client has not changed them, and the audited changes.
 */
@Service
public class PolicyService {

    public static final String CHANGED_MEANWHILE = "the rule changed meanwhile, try again";

    private final RuleOverrideRepository overrides;
    private final RuleChangeRepository changes;
    private final ReservationRules reservations;
    private final PlanRules plans;
    private final FineRules fines;
    private final PolicyDefaults defaults;
    private final UserService users;
    private final Clock clock;

    public PolicyService(RuleOverrideRepository overrides, RuleChangeRepository changes, ReservationRules reservations,
                         PlanRules plans, FineRules fines, PolicyDefaults defaults, UserService users, Clock clock) {
        this.overrides = overrides;
        this.changes = changes;
        this.reservations = reservations;
        this.plans = plans;
        this.fines = fines;
        this.defaults = defaults;
        this.users = users;
        this.clock = clock;
    }

    /** Every rule with its current value: the override when the client changed it, the default otherwise. */
    @Transactional(readOnly = true)
    public List<RuleResponse> rules() {
        Map<String, String> stored = overrides.findAll().stream()
            .collect(Collectors.toMap(RuleOverride::getRuleKey, RuleOverride::getValue));
        return Arrays.stream(RuleKey.values())
            .map(key -> RuleResponse.of(key, stored.getOrDefault(key.slug(), defaultValue(key))))
            .toList();
    }

    /** Validates and applies a new value, recording the old value, the new one, the author and the time (BR-33). */
    @Transactional
    public RuleResponse change(String email, String slug, String value) {
        RuleKey key = RuleKey.ofSlug(slug);
        String newValue = key.canonical(value);
        RuleOverride override = overrides.findByIdForUpdate(key.slug()).orElse(null);
        String oldValue = override == null ? defaultValue(key) : override.getValue();
        if (override == null) {
            override = new RuleOverride(key.slug(), newValue);
        } else {
            override.setValue(newValue);
        }
        try {
            overrides.saveAndFlush(override);
        } catch (DataIntegrityViolationException e) {
            // Another manager inserted the override of this rule first; its value and audit stay as they are.
            throw new BusinessRuleViolationException(CHANGED_MEANWHILE);
        }
        changes.save(new RuleChange(UUID.randomUUID().toString(), key.slug(), oldValue, newValue,
            users.fullNameOf(email), clock.instant()));
        return RuleResponse.of(key, newValue);
    }

    /** The audited changes, the latest first. */
    @Transactional(readOnly = true)
    public List<RuleChangeResponse> history() {
        return changes.findAllByOrderByChangedAtDesc().stream().map(RuleChangeResponse::of).toList();
    }

    /** BR-06: the longest short reservation; it is read when a reservation is created. */
    public Duration maxShortReservation() {
        return Duration.ofMinutes(Long.parseLong(effective(RuleKey.MAX_SHORT_RESERVATION)));
    }

    /** BR-04: the bike types a user group may see and reserve. */
    public Set<BikeType> allowedBikeTypes(UserGroup group) {
        EnumSet<BikeType> allowed = EnumSet.noneOf(BikeType.class);
        for (BikeType type : BikeType.values()) {
            if (groupsOf(type).contains(group)) {
                allowed.add(type);
            }
        }
        return allowed;
    }

    /** The campus time zone, in which plans start and end on whole days. */
    public ZoneId timeZone() {
        return plans.timeZone();
    }

    /** BR-14: how long an unpaid plan holds its bike before it expires. */
    public Duration paymentValidity() {
        return plans.paymentValidity();
    }

    /** BR-18: how long an offer holds its plan bike before the next applicant gets it. */
    public Duration offerValidity() {
        return plans.offerValidity();
    }

    /** BR-11: the plan price, read when a plan is created, so active plans keep the price they paid. */
    public BigDecimal planPrice(PlanType type) {
        return new BigDecimal(effective(switch (type) {
            case MONTH -> RuleKey.PLAN_PRICE_MONTH;
            case SEMESTER -> RuleKey.PLAN_PRICE_SEMESTER;
            case YEAR -> RuleKey.PLAN_PRICE_YEAR;
        }));
    }

    /** BR-11: the academic calendar with the semester end the client set, read when a plan is created. */
    public AcademicCalendar calendar() {
        List<LocalDate> semesterEnds = overrides.findById(RuleKey.SEMESTER_END.slug())
            .map(override -> List.of(LocalDate.parse(override.getValue())))
            .orElse(plans.semesterEnds());
        return new AcademicCalendar(plans.monthDays(), semesterEnds, plans.academicYearEnds());
    }

    /** BR-19: the overtime fine of a ride, with the amount per block the client set. */
    public BigDecimal overtimeFineAmount(long overtimeMinutes) {
        return OvertimeFine.amount(overtimeMinutes, new BigDecimal(effective(RuleKey.OVERTIME_FINE_PER_BLOCK)),
            fines.overtimeBlock(), fines.overtimeCap());
    }

    /** BR-14: the refundable deposit of a plan. */
    public BigDecimal deposit() {
        return new BigDecimal(effective(RuleKey.DEPOSIT));
    }

    /** BR-21: the fine for the user whose last no-show was the {@code noShowsInWindow}-th in the window. */
    public BigDecimal noShowFine(long noShowsInWindow) {
        return NoShowFine.amount(noShowsInWindow, Integer.parseInt(effective(RuleKey.NO_SHOW_FINE_FROM)),
            new BigDecimal(effective(RuleKey.NO_SHOW_AMOUNT)));
    }

    /** BR-21: whether that many no-shows in the window already warn the user. */
    public boolean noShowWarning(long noShowsInWindow) {
        return noShowsInWindow >= Integer.parseInt(effective(RuleKey.NO_SHOW_WARN_FROM));
    }

    /** BR-21: how far back the no-shows are counted. */
    public Duration noShowWindow() {
        return Duration.ofDays(Long.parseLong(effective(RuleKey.NO_SHOW_WINDOW)));
    }

    /** BR-15: in how many last days of a plan, its last day included, it can be renewed; read at the renewal. */
    public int renewalWindowDays() {
        return Integer.parseInt(effective(RuleKey.RENEWAL_WINDOW));
    }

    /** BR-24: how long after a fine its user can contest it; read at the contest. */
    public Duration contestWindow() {
        return Duration.ofDays(Long.parseLong(effective(RuleKey.CONTEST_WINDOW)));
    }

    /** BR-05: the most bikes a terminal may hold. */
    public int terminalAllowedCapacity() {
        return Integer.parseInt(effective(RuleKey.TERMINAL_ALLOWED_CAPACITY));
    }

    private String effective(RuleKey key) {
        return overrides.findById(key.slug()).map(RuleOverride::getValue).orElseGet(() -> defaultValue(key));
    }

    private String defaultValue(RuleKey key) {
        return switch (key) {
            case MAX_SHORT_RESERVATION -> Long.toString(reservations.maxDuration().toMinutes());
            case DEPOSIT -> money(defaults.deposit());
            case OVERTIME_FINE_PER_BLOCK -> money(fines.overtimePerBlock());
            case NO_SHOW_AMOUNT -> money(defaults.noShowAmount());
            case NO_SHOW_FINE_FROM -> Integer.toString(defaults.noShowFineFrom());
            case NO_SHOW_WARN_FROM -> Integer.toString(defaults.noShowWarnFrom());
            case NO_SHOW_WINDOW -> Integer.toString(defaults.noShowWindowDays());
            case RENEWAL_WINDOW -> Integer.toString(defaults.renewalWindowDays());
            case CONTEST_WINDOW -> Integer.toString(defaults.contestWindowDays());
            case TERMINAL_ALLOWED_CAPACITY -> Integer.toString(defaults.terminalAllowedCapacity());
            case PLAN_PRICE_MONTH -> money(plans.priceOf(PlanType.MONTH));
            case PLAN_PRICE_SEMESTER -> money(plans.priceOf(PlanType.SEMESTER));
            case PLAN_PRICE_YEAR -> money(plans.priceOf(PlanType.YEAR));
            case SEMESTER_END -> plans.semesterEnds().isEmpty() ? "" : plans.semesterEnds().get(0).toString();
            case E_BIKE_GROUPS, CARGO_BIKE_GROUPS, ADAPTED_BIKE_GROUPS -> defaultGroups();
        };
    }

    private Set<UserGroup> groupsOf(BikeType type) {
        return Arrays.stream(effective(bikeTypeKey(type)).split(",")).map(String::trim)
            .filter(name -> !name.isEmpty()).map(UserGroup::valueOf).collect(Collectors.toSet());
    }

    private static RuleKey bikeTypeKey(BikeType type) {
        return switch (type) {
            case E_BIKE -> RuleKey.E_BIKE_GROUPS;
            case CARGO_BIKE -> RuleKey.CARGO_BIKE_GROUPS;
            case ADAPTED_BIKE -> RuleKey.ADAPTED_BIKE_GROUPS;
        };
    }

    private static String defaultGroups() {
        return Arrays.stream(UserGroup.values()).map(Enum::name).sorted().collect(Collectors.joining(","));
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }
}
