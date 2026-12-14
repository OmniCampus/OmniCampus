@SCRUM-62
Feature: SCRUM-62 Unpaid fines block new reservations

  @SCRUM-977
  Scenario Outline: Operation refused while a fine is unpaid
    Given I have an unpaid fine
    When I <operation>
    Then the operation is rejected with the message "unpaid fines"

    Examples:
      | operation               |
      | reserve a bike          |
      | start an immediate ride |
      | subscribe to a plan     |
      | join the waiting list   |

  @SCRUM-976
  Scenario: A ride in progress when a fine becomes unpaid
    Given I am riding
    And one of my fines becomes unpaid
    When I end the ride at a terminal
    Then the ride ends normally

  @SCRUM-975
  Scenario: The block is lifted when my fines are paid
    Given I have an unpaid fine
    And all my fines are paid
    And an available e-bike at the terminal "Library"
    When I reserve it from 14:00 to 15:30 today
    Then the reservation is confirmed
