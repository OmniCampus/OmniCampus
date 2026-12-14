@SCRUM-53
Feature: SCRUM-53 Return the bike at the end of the plan

  # BR-15: a plan can be renewed in its last 7 days only if no applicant with a higher priority is waiting for that
  # bike type; ending a plan early refunds the deposit but not the price. A returned bike waits in MAINTENANCE for
  # the operator's inspection before it is offered again, and the deposit is held until then, so a damage can be taken
  # from it first (SCRUM-60, BR-22). A late return is fined from the deposit (BR-20): see
  # late-return.feature (SCRUM-58). The holder is an "other student", so tier 3 (BR-16).

  Background:
    Given I have a paid "MONTH" plan of an "E_BIKE"

  @SCRUM-1004
  Scenario: Return the bike at the end of the plan
    Given my plan ended and its bike is docked at a terminal
    When I confirm the end of my plan
    Then my plan is "CLOSED" and its deposit is held until the inspection
    And the bike waits for the operator's inspection
    When the operator inspects the bike and finds no damage
    Then my deposit of 50.00 EUR is refunded

  @SCRUM-1005
  Scenario: The bike must be docked to end the plan
    Given I am riding my plan bike
    When I confirm the end of my plan
    Then I am told "bike was not returned"

  @SCRUM-1002
  Scenario: End the plan early
    Given my plan has 10 days left, today included
    When I confirm the end of my plan
    Then my plan is "CLOSED" and its deposit is held until the inspection
    And the bike waits for the operator's inspection
    When the operator inspects the bike and finds no damage
    Then my deposit of 50.00 EUR is refunded
    And the plan price of 15.00 EUR is not refunded

  @SCRUM-1007
  Scenario Outline: Renew only in the last 7 days
    Given my plan has <days> days left, today included
    When I renew my plan
    Then the renewal is <outcome>

    Examples:
      | days | outcome  |
      | 8    | refused  |
      | 7    | accepted |
      | 1    | accepted |

  @SCRUM-1003
  Scenario: The renewal is charged and the plan continues for another period
    Given my plan has 3 days left, today included
    When I renew my plan
    Then my plan continues for another "MONTH" and 15.00 EUR is charged

  @SCRUM-1006
  Scenario: An applicant with a higher priority is waiting
    Given my plan has 3 days left, today included
    And a tier 1 applicant waits for an "E_BIKE"
    When I renew my plan
    Then I am told "an applicant with a higher priority is waiting for this bike type"

  @SCRUM-1008
  Scenario: An applicant with the same priority does not stop the renewal
    Given my plan has 3 days left, today included
    And a tier 3 applicant waits for an "E_BIKE"
    When I renew my plan
    Then the renewal is accepted

  @SCRUM-1009
  Scenario: The returned bike is offered again after the operator's inspection
    Given my plan ended and its bike is docked at a terminal
    And a tier 3 applicant waits for an "E_BIKE"
    And I confirm the end of my plan
    When the operator inspects the bike and finds no damage
    And the operator activates the bike after the inspection
    Then the applicant receives the offer of the bike
