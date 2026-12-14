@SCRUM-43 @fleet
Feature: SCRUM-43 Terminal details

  @SCRUM-933
  Scenario: Bikes with type, battery and whether they can be taken
    Given the terminal "Library" has an "E_BIKE" with 80% of battery and a "CARGO_BIKE" with 15%
    When I open the details of "Library"
    Then the "E_BIKE" is listed with 80% of battery as "AVAILABLE"
    And the "CARGO_BIKE" is listed with 15% of battery as "CHARGING"

  @SCRUM-931
  Scenario: Bikes below the reservation threshold cannot be reserved
    Given the terminal "Library" has an "E_BIKE" with 80% of battery and a "CARGO_BIKE" with 15%
    When I open the details of "Library"
    Then only the "E_BIKE" can be reserved

  @SCRUM-930
  Scenario: Free docks
    Given the terminal "Library" with 4 docks holds 3 bikes
    When I open the details of "Library"
    Then the details show 1 free dock

  # The map and the list view both open the details with the id of a listed terminal; the page is covered by the
  # frontend test (MapPage.test.tsx).
  @SCRUM-932
  Scenario: Details reachable from the list of terminals
    Given the terminal "Library" is in the list of terminals
    When I open the details of "Library" from the list
    Then I see the details of "Library"
