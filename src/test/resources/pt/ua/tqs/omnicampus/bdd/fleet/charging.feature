@SCRUM-49
Feature: SCRUM-49 Bikes charge while docked

  @SCRUM-134
  Scenario: Docked bike charges
    Given a bike docked at the terminal "Library" with 30% of battery
    When telemetry reports it charging for 30 minutes
    Then the bike shows a higher battery level and the state "charging"

  @SCRUM-135
  Scenario: Bike becomes available when charged enough
    Given a docked bike with 15% of battery, not available for reservation
    When telemetry reports its battery at 20%
    Then the bike is available for reservation

  @SCRUM-136
  Scenario: Dock that does not charge
    Given a docked bike whose battery has not increased for 60 minutes while below 100%
    Then the dock is flagged to the operator as "not charging"
