@SCRUM-67
Feature: SCRUM-67 Priority profile

  Scenario: Declare a priority criterion
    Given I am registered as a student
    When I declare reduced mobility
    Then my profile shows the referral with the status "PENDING"
    And my priority tier is 3

  Scenario: A claim counts only once verified
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager verifies my referral
    Then my profile shows the referral with the status "VERIFIED"
    And my priority tier is 1

  Scenario: A claim that is no longer pending cannot be decided again
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager verifies my referral
    And the client manager verifies my referral again
    Then the operation is rejected

  Scenario: The client manager rejects a referral with a reason
    Given I am registered as a student
    When I declare a social support grant
    And the client manager rejects my referral with the reason "no supporting document"
    Then my profile shows the referral with the status "REJECTED"
    And my priority tier is 3

  Scenario: A rejection without a reason is refused
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager rejects my referral without a reason
    Then the operation is rejected

  Scenario: A rejected criterion can be declared again
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager rejects my referral with the reason "no supporting document"
    When I declare reduced mobility
    Then my profile shows the referral with the status "PENDING"
    And my priority tier is 3

  Scenario: A student living more than 3 km from campus is in tier 2
    Given I am registered as a student
    When I declare living more than 3 km from campus
    And the client manager verifies my referral
    Then my priority tier is 2

  Scenario: Staff stay in the lowest tier even with a verified distance
    Given I am registered as staff
    When I declare living more than 3 km from campus
    And the client manager verifies my referral
    Then my priority tier is 4

  Scenario: The client manager sees a pending declaration with its claimant
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager reads the pending referrals
    Then the referral is listed for the claimant

  Scenario: Only the end user and the client manager see the claims
    Given another end user declared reduced mobility
    When I am an operator
    And I try to read the pending referrals
    Then the response status is 403
