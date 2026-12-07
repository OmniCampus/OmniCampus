@SCRUM-42 @fleet
Feature: SCRUM-42 Terminals on a map

  # The database is shared by the whole run and holds terminals of other scenarios, so every assertion is about the
  # terminals this scenario created, found by id in GET /api/terminals, which is what the map page draws.
  #
  # The map page polls GET /api/terminals every 20 seconds. The 30 seconds of the third scenario are that refresh
  # interval plus the request, a property of the page (covered by the frontend test), not a backend delay: the API
  # reflects a returned bike immediately, which is what the step asserts.

  @SCRUM-117
  Scenario: Terminals are shown at their location
    Given 5 active terminals
    When I open the map
    Then I see 5 markers, each at its terminal's location
    And each marker shows the number of available bikes and of free docks

  @SCRUM-120
  Scenario: Empty and full terminals stand out
    Given the terminal "Train Station" has no available bike
    And the terminal "Engineering" has no free dock
    When I open the map
    Then "Train Station" is marked as empty and "Engineering" as full

  @SCRUM-118
  Scenario: The map follows the fleet
    Given I have the map open
    When a bike is returned to the terminal "Library"
    Then the counts of "Library" are updated within 30 seconds

  @SCRUM-119
  Scenario: Inactive terminals are hidden
    Given the terminal "Sports Complex" was deactivated by the operator
    When I open the map
    Then "Sports Complex" is not shown
