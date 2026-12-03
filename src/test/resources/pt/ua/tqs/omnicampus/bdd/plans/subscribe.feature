@SCRUM-51
Feature: SCRUM-51 Subscribe to a rental plan

  @SCRUM-166
  Scenario Outline: Plan end date
    Given the current semester ends on 2027-02-05 and the academic year on 2027-07-31
    And a plan bike of type "E_BIKE" is free
    When I subscribe to the "<plan>" plan starting on 2026-11-20
    Then my plan is active until the end of <end>

    Examples:
      | plan     | end        |
      | MONTH    | 2026-12-19 |
      | SEMESTER | 2027-02-05 |
      | YEAR     | 2027-07-31 |

  @SCRUM-165
  Scenario: The bike is reserved for me during the whole plan
    Given I have an active plan with the bike "UVS-0042"
    When the bike is docked at a terminal
    Then it is not available to other users
    And I can start a ride on it without a reservation

  @SCRUM-164
  Scenario: One active plan per user
    Given I have an active plan
    When I subscribe to another plan
    Then the subscription is rejected

  @SCRUM-163
  Scenario: No plan bike is free
    Given no plan bike of type "E_BIKE" is free
    When I subscribe to a plan for an "E_BIKE"
    Then I am placed in the waiting list (US-14)
