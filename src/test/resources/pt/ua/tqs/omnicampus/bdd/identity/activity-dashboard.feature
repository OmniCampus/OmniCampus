@SCRUM-68
Feature: SCRUM-68 My activity dashboard

  Scenario: Ride in progress with the time left before overtime
    Given I have a ride in progress that is due in 25 minutes
    When I open my dashboard
    Then it shows my ride with 25 minutes left before overtime

  Scenario: Active reservation
    Given I have a confirmed reservation that starts at 14:00
    When I open my dashboard
    Then it shows my reservation from 14:00 to 15:30

  Scenario: Rental plan
    Given I have an active plan
    When I open my dashboard
    Then it shows my plan with its end date

  Scenario: Waiting-list request
    Given I am in the waiting list for a "CARGO_BIKE"
    When I open my dashboard
    Then it shows my waiting-list request with its position

  Scenario: Past rides with their fines
    Given I ended a ride 10 minutes late at "Engineering"
    When I open my dashboard
    Then my past ride shows its date, its terminals, its duration and a fine of 0.50 EUR
    And my fines show 0.50 EUR for "overtime of 10 minutes" with the status "UNPAID"

  Scenario: Only my own data
    Given another user ended a ride 10 minutes late at "Engineering"
    And I ended a ride 0 minutes late at "Engineering"
    When I open my dashboard
    Then I see only my own ride and no fine
