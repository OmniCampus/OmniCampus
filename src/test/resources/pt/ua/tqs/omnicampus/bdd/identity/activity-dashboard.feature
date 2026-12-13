@SCRUM-68
Feature: SCRUM-68 My activity dashboard

  # The deposit of a plan, the deadline of an offer and the payments and refunds in the money list are shown once the
  # stories that create them land: SCRUM-52 (deposit, refunds), SCRUM-56 (offers) and SCRUM-61 (payments).

  @SCRUM-904
  Scenario: Ride in progress with the time left before overtime
    Given I have a ride in progress that is due in 25 minutes
    When I open my dashboard
    Then it shows my ride with 25 minutes left before overtime

  @SCRUM-910
  Scenario: Ride past its due time
    Given I have a ride in progress that was due 10 minutes ago
    When I open my dashboard
    Then it shows my ride as 10 minutes overdue

  @SCRUM-909
  Scenario: Active reservation
    Given I have a confirmed reservation that starts at 14:00
    When I open my dashboard
    Then it shows my reservation from 14:00 to 15:30 with 150 minutes left

  @SCRUM-908
  Scenario: Rental plan
    Given I have an active plan
    When I open my dashboard
    Then it shows my plan with its end date

  @SCRUM-907
  Scenario: Waiting-list request
    Given I am in the waiting list for a "CARGO_BIKE"
    When I open my dashboard
    Then it shows my waiting-list request with its position

  @SCRUM-906
  Scenario: Past rides with their fines
    Given I ended a ride 10 minutes late at "Engineering"
    When I open my dashboard
    Then my past ride shows its date, its terminals, its duration and a fine of 0.50 EUR
    And my fines show 0.50 EUR for "overtime of 10 minutes" with the status "UNPAID"

  @SCRUM-905
  Scenario: Only my own data
    Given another user ended a ride 10 minutes late at "Engineering"
    And another user has an active plan
    And another user has a confirmed reservation that starts at 14:00
    And I ended a ride 0 minutes late at "Engineering"
    When I open my dashboard
    Then I see only my own ride, plan and reservation
