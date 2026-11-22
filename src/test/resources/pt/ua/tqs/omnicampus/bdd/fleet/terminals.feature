@SCRUM-70
Feature: SCRUM-70 Register a terminal

  Background:
    Given I am logged in with the role "OPERATOR"

  Scenario: Register a terminal
    When I register the terminal "Library" with 12 charging docks at a valid location
    Then the terminal appears in the list with 12 free docks

  Scenario: Duplicate name
    Given the terminal "Library" exists
    When I register another terminal named "Library"
    Then the registration is rejected

  Scenario: Invalid number of docks
    When I register a terminal with 0 docks
    Then the registration is rejected with a validation error

  Scenario: Terminal with bikes cannot be deactivated
    Given the terminal "Library" holds 3 bikes
    When I deactivate it
    Then the operation is rejected
