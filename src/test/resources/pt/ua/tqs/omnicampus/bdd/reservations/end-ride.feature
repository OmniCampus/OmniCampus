@SCRUM-47
Feature: SCRUM-47 End a ride at a terminal

  @SCRUM-144
  Scenario: Return within the allowed time
    Given I have a ride in progress that started 40 minutes ago
    And the terminal "Engineering" has a free dock
    When I end the ride at the terminal "Engineering"
    Then the ride is closed with a duration of 40 minutes and no overtime
    And the bike is docked at "Engineering"

  @SCRUM-145
  Scenario: Return to a full terminal
    Given the terminal "Engineering" has no free dock
    When I end the ride at the terminal "Engineering"
    Then the operation is rejected
    And I am shown the nearest terminals with free docks

  @SCRUM-146
  Scenario: Return after the allowed time
    Given my ride had to end at 15:30
    When I end it at 16:00 at a terminal with a free dock
    Then the ride is closed with 30 minutes of overtime
    And an overtime fine is created (US-17)
