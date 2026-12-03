@SCRUM-72
Feature: SCRUM-72 Manage the bike lifecycle

  @SCRUM-140
  Scenario: Activate a bike
    Given a bike in the state "MAINTENANCE" with no open ticket
    When I activate it
    Then its state is "AVAILABLE"

  @SCRUM-143
  Scenario: Deactivate an available bike
    Given a bike in the state "AVAILABLE"
    When I deactivate it
    Then its state is "MAINTENANCE"

  @SCRUM-142
  Scenario Outline: Invalid transitions are rejected
    Given a bike in the state "<from>"
    When I try to move it to "<to>"
    Then the operation is rejected and the state stays "<from>"

    Examples:
      | from     | to        |
      | IN_USE   | RETIRED   |
      | RESERVED | RETIRED   |
      | RETIRED  | AVAILABLE |
      | IN_USE   | AVAILABLE |

  @SCRUM-141
  Scenario: Bike with an open ticket cannot be activated
    Given a bike in the state "MAINTENANCE" with an open ticket
    When I activate it
    Then the operation is rejected
