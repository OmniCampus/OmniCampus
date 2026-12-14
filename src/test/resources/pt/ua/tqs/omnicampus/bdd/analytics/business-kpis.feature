@SCRUM-83
Feature: SCRUM-83 Business KPIs

  # BR-34: KPIs are computed from recorded events, never typed in; the contractual availability target is 90 %.
  # "I" am the client manager. The database is shared by the whole run, so the scenarios use days of their own in 2027
  # or compare the KPIs before and after what they add.

  @SCRUM-929
  Scenario: Utilization per day and bike type
    Given the KPIs of 2027-05-19 were read the next day at noon
    And two short-use "E_BIKE" rides of 3 hours from "Rectorate" on 2027-05-19
    When I read the KPIs of 2027-05-19 the next day at noon
    Then the short-use "E_BIKE" bikes were in use 6 hours more that day, as a share of their fleet time

  @SCRUM-927
  Scenario: Plan bikes are counted apart
    Given the KPIs of today were read
    And I have an active plan
    When I read the KPIs of today
    Then one more "E_BIKE" plan bike is held by a plan today
    And one more "SEMESTER" plan is active

  @SCRUM-922
  Scenario: Availability against the SLA
    Given the KPIs of 2027-05-18 were read the next day at noon
    And a bike was in maintenance from 10:00 to 16:00 on 2027-05-18
    When I read the KPIs of 2027-05-18 the next day at noon
    Then the maintenance time of that day is 6 hours more, and availability is checked against the 90 % target

  @SCRUM-923
  Scenario: Uses per day per terminal, in the date range only
    Given two short-use "E_BIKE" rides of 3 hours from "Rectorate" on 2027-05-17
    When I read the KPIs of 2027-05-17 the next day at noon
    Then "Rectorate" has 2 uses on 2027-05-17
    When I read the KPIs of 2027-05-16 the next day at noon
    Then "Rectorate" has no use

  @SCRUM-926
  Scenario: Waiting-list length per plan and tier
    Given the KPIs of today were read
    And another user waits for a "SEMESTER" plan for a "CARGO_BIKE"
    When I read the KPIs of today
    Then the "SEMESTER" waiting list has one more request in the tier of that request

  @SCRUM-928
  Scenario: Time to repair and tickets closed within the SLA
    Given on 2027-05-16 a HIGH ticket was closed 2 hours after it opened and another one 9 hours after
    When I read the KPIs of 2027-05-16 the next day at noon
    Then the mean time to repair is 330 minutes and its 90th percentile 540 minutes
    And 50 % of the tickets were closed within the SLA

  # Contested fines are added when a fine can be contested (SCRUM-63).
  @SCRUM-925
  Scenario: Fines issued and paid
    Given on 2027-05-15 a ride ended 10 minutes late and its fine was paid
    When I read the KPIs of 2027-05-15 the next day at noon
    Then 1 fine was issued for its amount and 1 was paid

  @SCRUM-924
  Scenario: A date range is at most 92 days
    When I read the KPIs from 2027-01-01 to 2027-06-01
    Then the KPIs are refused with "the range must be at most 92 days"
