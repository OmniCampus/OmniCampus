@SCRUM-41
Feature: SCRUM-41 Find available bikes per terminal

  @SCRUM-123
  Scenario: Availability per terminal
    Given the terminal "Library" has 3 available e-bikes and 1 e-bike in maintenance
    When I search for available bikes
    Then the terminal "Library" shows 3 available e-bikes

  @SCRUM-122
  Scenario: Filter by bike type
    Given the terminal "Residences" has 2 available e-bikes and 1 available cargo bike
    When I filter by the type "CARGO_BIKE"
    Then the terminal "Residences" shows 1 available bike

  @SCRUM-121
  Scenario: Bikes nobody can take are not counted
    Given a bike that is reserved, in use, in maintenance, retired or held by a rental plan
    When I search for available bikes
    Then that bike is not counted as available
