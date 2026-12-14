@SCRUM-73
Feature: SCRUM-73 Fleet status dashboard

  # BR-04: a bike is offered with at least 20 % battery and telemetry younger than 5 minutes.
  # BR-10: a dock is not charging when its bike's battery has not risen for 60 minutes. BR-30: plans not returned.
  # "I" am the operator. The database is shared by the whole run, so the fleet totals are compared before and after.

  @SCRUM-946
  Scenario: Bikes per lifecycle state, for the fleet and per terminal, short-reservation and plan bikes apart
    Given the fleet dashboard was read
    And the terminal "Dashboard" with 6 docks holds an available short-use bike, a short-use bike in maintenance and a plan bike in maintenance
    When I read the fleet dashboard
    Then "Dashboard" holds 1 "SHORT" bike "AVAILABLE", 1 "SHORT" bike "MAINTENANCE" and 1 "PLAN" bike "MAINTENANCE"
    And the fleet has 1 more "SHORT" bike "AVAILABLE", 1 more "SHORT" bike "MAINTENANCE" and 1 more "PLAN" bike "MAINTENANCE"

  @SCRUM-943
  Scenario: Terminal occupancy and docks not charging
    Given the terminal "Chargers" with 4 docks holds two bikes reporting 60 % of battery
    And 61 minutes later only the second one has charged
    When I read the fleet dashboard
    Then "Chargers" is 50.00 % occupied with 1 dock not charging

  @SCRUM-945
  Scenario: Bikes below the reservation threshold and with no recent telemetry
    Given a short-use bike at "Checks" reported 19 % of battery just now
    And a short-use bike at "Checks" reported 80 % of battery 6 minutes ago
    And a short-use bike at "Checks" reported 20 % of battery just now
    When I read the fleet dashboard
    Then only the first bike is listed below the reservation threshold of 20 %
    And only the second bike is listed with no telemetry for more than 5 minutes

  @SCRUM-948
  Scenario: Open maintenance tickets ordered by SLA deadline
    Given a NORMAL ticket is opened for a bike at "Workshop"
    And an hour later a HIGH ticket is opened for another bike at "Workshop"
    When I read the fleet dashboard
    Then the HIGH ticket comes before the NORMAL ticket, by SLA deadline

  @SCRUM-947
  Scenario: Plans flagged NOT_RETURNED
    Given a monthly plan of a plan bike starting on "2026-03-01"
    When the plan bike is 30 days late and the daily job runs
    And I read the fleet dashboard
    Then the plan of that bike is listed as not returned

  @SCRUM-944
  Scenario: Data at most 30 seconds old
    Given a short-use bike at "Live" reported 80 % of battery just now
    And the fleet dashboard was read
    When that bike reports 10 % of battery
    And I read the fleet dashboard
    Then the bike is listed below the reservation threshold
    And the dashboard was generated at most 30 seconds ago
