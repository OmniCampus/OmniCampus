package pt.ua.tqs.omnicampus.identity.api;

import java.time.Instant;

import pt.ua.tqs.omnicampus.identity.domain.AccountChange;

/** A recorded change of an account (SCRUM-69): the field, its old and new value, the admin's id
 * and name, and the time. */
public record AccountChangeResponse(String field, String oldValue, String newValue, String changedBy,
                                    String changedByName, Instant changedAt) {

    public static AccountChangeResponse of(AccountChange change, String adminName) {
        return new AccountChangeResponse(change.getField(), change.getOldValue(), change.getNewValue(),
            change.getChangedBy(), adminName, change.getChangedAt());
    }
}
