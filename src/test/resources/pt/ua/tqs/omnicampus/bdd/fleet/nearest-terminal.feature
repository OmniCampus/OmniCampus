@SCRUM-44 @fleet
Feature: SCRUM-44 Nearest terminal with a bike or a free dock

  # The third acceptance criterion (suggesting the nearest terminals with free docks when ending a ride at a full
  # terminal) is the scenario "Full terminal at the end of a ride" of SCRUM-47 in reservations/end-ride.feature, which
  # now uses this story's ranking.
  #
  # The database is shared by the whole run, so every scenario places its terminals around a point of its own, far
  # from the campus and from the other scenarios; the nearest terminals are then always this scenario's.

  Background:
    Given I am at a spot with the terminals "Canteen" 100 m, "Library" 300 m and "Rectory" 600 m away

  @SCRUM-941
  Scenario: Terminals ordered by distance
    When I look for the terminals nearest to me
    Then they are listed in the order "Canteen", "Library", "Rectory"

  @SCRUM-939
  Scenario: Nearest terminal with an available bike of a given type
    Given "Library" has an available "E_BIKE" and "Canteen" has none
    When I look for the nearest terminal with an available "E_BIKE"
    Then the nearest is "Library"

  @SCRUM-938
  Scenario: Nearest terminal with a free dock
    Given "Canteen" has no free dock
    When I look for the nearest terminal with a free dock
    Then the nearest is "Library"

  @SCRUM-940
  Scenario: Location not shared
    When I do not share my location and choose "Rectory" as the starting terminal
    Then they are listed in the order "Rectory", "Library", "Canteen"

