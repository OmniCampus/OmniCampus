@SCRUM-71
Feature: SCRUM-71 Register a bike

  Background:
    Given I am logged in with the role "OPERATOR"

  @SCRUM-113
  Scenario: Register an e-bike
    Given the terminal "Library" has a free dock
    When I register an "E_BIKE" with frame number "UVS-0042" for "SHORT" use at "Library"
    Then the bike is created in the state "MAINTENANCE"
    And it is not available until I activate it

  @SCRUM-115
  Scenario: Duplicate frame number
    Given a bike with frame number "UVS-0042" exists
    When I register another bike with that frame number
    Then the registration is rejected

  @SCRUM-114
  Scenario: Terminal is full
    Given the terminal "Library" has no free dock
    When I register a bike at "Library"
    Then the registration is rejected with the message "terminal is full"
