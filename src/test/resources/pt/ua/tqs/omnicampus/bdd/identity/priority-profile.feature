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

  Scenario: The client manager rejects a referral with a reason
    Given I am registered as a student
    When I declare a social support grant
    And the client manager rejects my referral with the reason "no supporting document"
    Then my profile shows the referral with the status "REJECTED"
    And my priority tier is 3

  Scenario: Staff are in the lowest tier until a claim is verified
    Given I am registered as staff
    When I declare living more than 3 km from campus
    And the client manager verifies my referral
    Then my priority tier is 2

  Scenario: Only the end user and the client manager see the claims
    Given another end user declared reduced mobility
    When I am an operator
    And I try to read the pending referrals
    Then the response status is 403
