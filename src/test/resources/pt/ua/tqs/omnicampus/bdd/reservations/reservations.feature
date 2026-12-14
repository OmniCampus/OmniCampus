@SCRUM-45
Feature: SCRUM-45 Reserve a bike for a period

  @SCRUM-154
  Scenario: Successful reservation
    Given an available e-bike at the terminal "Library"
    And the maximum short reservation is 120 minutes
    When I reserve it from 14:00 to 15:30 today
    Then the reservation is confirmed
    And the bike state is "RESERVED"

  @SCRUM-151
  Scenario: Period longer than the maximum
    Given the maximum short reservation is 120 minutes
    When I reserve a bike from 14:00 to 17:00
    Then the reservation is rejected with the message "maximum duration exceeded"

  @SCRUM-954
  Scenario: Period that starts too far ahead
    Given a reservation can start at most 24 hours ahead
    When I reserve a bike from 15:00 to 16:00 tomorrow
    Then the reservation is rejected with the message "reservation starts too far ahead"

  @SCRUM-152
  Scenario: Two users reserve the same bike at the same time
    Given a single available e-bike at the terminal "Library"
    When two users reserve it concurrently
    Then exactly one reservation is confirmed
    And the other user is told the bike is no longer available

  @SCRUM-155
  Scenario: One active reservation per user
    Given I already have an active reservation or ride
    When I reserve another bike
    Then the reservation is rejected

  @SCRUM-153
  Scenario: Period in the past
    When I reserve a bike for a period that starts in the past
    Then the reservation is rejected

  @SCRUM-148
  Scenario: User with unpaid fines
    Given I have an unpaid fine
    And an available e-bike at the terminal "Library"
    When I reserve it from 14:00 to 15:30 today
    Then the reservation is rejected with the message "unpaid fines"
    And the bike state is "AVAILABLE"
