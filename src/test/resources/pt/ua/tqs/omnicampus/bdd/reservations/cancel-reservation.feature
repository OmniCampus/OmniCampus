@SCRUM-48
Feature: SCRUM-48 Cancel a reservation and release no-shows

  @SCRUM-952
  Scenario: Cancel before the start time
    Given I have a confirmed reservation that starts at 14:00
    When I cancel it at 13:30
    Then my reservation is "CANCELLED" in my history
    And the bike state is "AVAILABLE"

  @SCRUM-949
  Scenario: Too late to cancel
    Given I have a confirmed reservation that starts at 14:00
    When I cancel it at 14:00
    Then the cancellation is rejected with the message "reservation can only be cancelled before its start time"
    And the bike state is "RESERVED"

  @SCRUM-953
  Scenario: Reservation not started within 15 minutes
    Given I have a confirmed reservation that starts at 14:00
    When it is 14:15 and I have not started the ride
    Then my reservation is "NO_SHOW" in my history
    And the bike state is "AVAILABLE"

  @SCRUM-950
  Scenario: Ride started within the 15 minutes
    Given I have a confirmed reservation that starts at 14:00
    When I start the ride at 14:14
    Then my reservation is "STARTED" in my history
    And the bike state is "IN_USE"

  @SCRUM-951
  Scenario: A ride in progress cannot be cancelled
    Given I have a confirmed reservation that starts at 14:00
    And I start the ride at 14:05
    When I cancel it at 14:10
    Then the cancellation is rejected with the message "a ride in progress cannot be cancelled"
    And the bike state is "IN_USE"
