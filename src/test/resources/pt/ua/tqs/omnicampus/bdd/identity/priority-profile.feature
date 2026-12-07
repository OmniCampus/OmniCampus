@SCRUM-67
Feature: SCRUM-67 Priority profile

  @SCRUM-107
  Scenario: Declare a priority criterion
    Given I am registered as a student
    When I declare reduced mobility
    Then my profile shows the claim with the status "PENDING"
    And my priority tier is 3

  @SCRUM-110
  Scenario: A claim counts only once verified
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager verifies my claim
    Then my profile shows the claim with the status "VERIFIED"
    And my priority tier is 1

  @SCRUM-105
  Scenario: A claim that is no longer pending cannot be decided again
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager verifies my claim
    And the client manager verifies my claim again
    Then the operation is rejected

  @SCRUM-106
  Scenario: The client manager rejects a claim with a reason
    Given I am registered as a student
    When I declare a social support grant
    And the client manager rejects my claim with the reason "no supporting document"
    Then my profile shows the claim with the status "REJECTED"
    And my priority tier is 3

  @SCRUM-109
  Scenario: A rejection without a reason is refused
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager rejects my claim without a reason
    Then the operation is rejected

  @SCRUM-111
  Scenario: A rejected criterion can be declared again
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager rejects my claim with the reason "no supporting document"
    When I declare reduced mobility
    Then my profile shows the claim with the status "PENDING"
    And my priority tier is 3

  @SCRUM-108
  Scenario: A student living more than 3 km from campus is in tier 2
    Given I am registered as a student
    When I declare living more than 3 km from campus
    And the client manager verifies my claim
    Then my priority tier is 2

  @SCRUM-112
  Scenario: Staff stay in the lowest tier even with a verified distance
    Given I am registered as staff
    When I declare living more than 3 km from campus
    And the client manager verifies my claim
    Then my priority tier is 4

  @SCRUM-104
  Scenario: The client manager sees a pending declaration with its claimant
    Given I am registered as a student
    When I declare reduced mobility
    And the client manager reads the pending claims
    Then the claim is listed for the claimant

  @SCRUM-103
  Scenario: Only the end user and the client manager see the claims
    Given another end user declared reduced mobility
    When I am an operator
    And I try to read the pending claims
    Then the response status is 403
