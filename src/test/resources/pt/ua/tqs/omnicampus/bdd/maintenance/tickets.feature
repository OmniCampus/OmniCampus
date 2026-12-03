@SCRUM-76
Feature: SCRUM-76 Open a maintenance ticket with an SLA deadline

  @SCRUM-156
  Scenario Outline: Deadline from severity
    Given the SLA is 8 hours for "HIGH" and 48 hours for "NORMAL" tickets
    When I open a "<severity>" ticket at 2026-11-24 10:00
    Then the ticket deadline is <deadline>

    Examples:
      | severity | deadline         |
      | HIGH     | 2026-11-24 18:00 |
      | NORMAL   | 2026-11-26 10:00 |

  @SCRUM-157
  Scenario: Bike leaves service
    Given a bike in the state "AVAILABLE"
    When I open a ticket for it
    Then the bike state is "MAINTENANCE"

  @SCRUM-158
  Scenario: Bike in use
    Given a bike in the state "IN_USE"
    When I open a ticket for it
    Then the bike moves to "MAINTENANCE" as soon as the ride ends
