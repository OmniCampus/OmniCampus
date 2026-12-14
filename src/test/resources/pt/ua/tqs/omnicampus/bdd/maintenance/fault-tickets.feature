@SCRUM-82
Feature: SCRUM-82 Fault events open maintenance tickets

  @SCRUM-993
  Scenario Outline: Severity from the fault code
    Given a bike in service
    When telemetry reports the fault "<code>"
    Then an open "<severity>" ticket has the fault code "<code>"

    Examples:
      | code    | severity |
      | BRAKE   | HIGH     |
      | LOCK    | HIGH     |
      | BATTERY | NORMAL   |
      | MOTOR   | NORMAL   |

  @SCRUM-995
  Scenario: A repeated fault does not open a second ticket
    Given a bike in service
    When telemetry reports the fault "BRAKE" twice
    Then the bike has 1 ticket

  @SCRUM-992
  Scenario: The bike leaves service at once
    Given a bike in service
    When telemetry reports the fault "BRAKE"
    Then the bike state is "MAINTENANCE"

  @SCRUM-994
  Scenario: A bike in use leaves service when the ride ends
    Given a bike in the state "IN_USE"
    When telemetry reports the fault "BRAKE"
    Then the bike moves to "MAINTENANCE" as soon as the ride ends
