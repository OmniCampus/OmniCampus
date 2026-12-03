@SCRUM-50
Feature: SCRUM-50 Low-battery bikes cannot be reserved

  @SCRUM-137
  Scenario Outline: Reservation threshold
    Given the reservation threshold is 20% of battery
    And an otherwise available e-bike reporting <battery>% of battery
    When I search for available bikes
    Then the bike is <listed>

    Examples:
      | battery | listed     |
      | 19      | not listed |
      | 20      | listed     |
      | 21      | listed     |

  @SCRUM-138
  Scenario: Battery drops after the search
    Given a bike was listed as available
    And telemetry then reports its battery at 15%
    When I reserve it
    Then the reservation is rejected with the message "battery too low"

  @SCRUM-139
  Scenario: Stale telemetry
    Given a bike has sent no telemetry for more than 5 minutes
    When I search for available bikes
    Then the bike is not listed
