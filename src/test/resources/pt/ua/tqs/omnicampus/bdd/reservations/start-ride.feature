@SCRUM-46
Feature: SCRUM-46 Start a ride

  @SCRUM-149
  Scenario: Immediate use
    Given an available e-bike at the terminal "Library"
    And I have no active reservation or ride
    When I start an immediate use of that bike
    Then a ride starts now
    And the bike state is "IN_USE"

  @SCRUM-147
  Scenario: Start a reserved ride
    Given I have a confirmed reservation that starts at 14:00
    When I start the ride at 14:05
    Then the bike state is "IN_USE"
    And the ride must end by the end of the reserved period

  @SCRUM-150
  Scenario: Bike reserved by someone else
    Given a bike is reserved by another user
    When I try to start a ride on it
    Then the operation is rejected

  @SCRUM-168
  Scenario: User with unpaid fines cannot start a ride
    Given I have an unpaid fine
    And an available e-bike at the terminal "Library"
    When I start an immediate use of that bike
    Then the ride is rejected with the message "unpaid fines"
    And the bike state is "AVAILABLE"
