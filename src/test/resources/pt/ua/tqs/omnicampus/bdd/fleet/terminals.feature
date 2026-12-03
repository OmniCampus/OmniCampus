@SCRUM-70
Feature: SCRUM-70 Register a terminal

  Background:
    Given I am logged in with the role "OPERATOR"

  @SCRUM-130
  Scenario: Register a terminal
    When I register the terminal "Library" with 12 charging docks at a valid location
    Then the terminal appears in the list with 12 free docks

  @SCRUM-132
  Scenario: Duplicate name
    Given the terminal "Library" exists
    When I register another terminal named "Library"
    Then the registration is rejected

  @SCRUM-131
  Scenario: Invalid number of docks
    When I register a terminal with 0 docks
    Then the registration is rejected with a validation error

  @SCRUM-129
  Scenario: Terminal with bikes cannot be deactivated
    Given the terminal "Library" holds 3 bikes
    When I deactivate it
    Then the operation is rejected
