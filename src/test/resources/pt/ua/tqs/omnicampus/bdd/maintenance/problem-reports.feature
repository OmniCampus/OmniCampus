@SCRUM-75
Feature: SCRUM-75 Report a problem with a bike

  # BR-29: brakes and lock are safety problems, with a HIGH ticket due in 8 hours; any other problem opens a NORMAL
  # ticket, due in 48 hours, for the operator to triage.

  Scenario Outline: A safety problem takes an available bike out of service
    Given an available bike at a terminal
    When I report a "<category>" problem with it
    Then a "HIGH" ticket is opened for the bike
    And the bike state is "MAINTENANCE"

    Examples:
      | category |
      | BRAKES   |
      | LOCK     |

  Scenario: A safety problem with the bike I ride takes it out of service when the ride ends
    Given an available bike at a terminal
    And I am riding it
    When I report a "BRAKES" problem with it
    Then a "HIGH" ticket is opened for the bike
    And the bike stays "IN_USE" until the ride ends, then is "MAINTENANCE"

  Scenario Outline: Any other problem opens a NORMAL ticket and the bike stays in service
    Given an available bike at a terminal
    When I report a "<category>" problem with it
    Then a "NORMAL" ticket is opened for the bike
    And the bike state is "AVAILABLE"

    Examples:
      | category |
      | TYRE     |
      | BATTERY  |
      | LIGHTS   |
      | OTHER    |

  Scenario: I see the status of the problems I reported
    Given I reported a "TYRE" problem and a "LIGHTS" problem
    And the operator assigned the ticket of the "TYRE" problem to a technician
    And another user reported a problem
    When I list my problem reports
    Then I see "TYRE" as "ASSIGNED" and "LIGHTS" as "OPEN", and no other report
