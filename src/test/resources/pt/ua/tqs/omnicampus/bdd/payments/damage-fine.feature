@SCRUM-60
Feature: SCRUM-60 Damage fine

  # BR-22: damage found at the inspection is fined from the client's price list, charged to the last user of the bike,
  # and taken from the deposit first for plan bikes. The price list of the test profile: BRAKES 25.00, WHEEL 40.00 and
  # FRAME 120.00 EUR; the deposit is 50.00 EUR. Contesting a fine (US-23) comes with SCRUM-63.

  @SCRUM-965
  Scenario: The operator records damage from the price list; the fine is linked to the plan and taken from the deposit
    Given I have a paid "MONTH" plan of an "E_BIKE"
    And my plan ended and its bike is docked at a terminal
    And I confirm the end of my plan
    When the operator inspects the bike and finds "BRAKES"
    Then I have a fine of 25.00 EUR for my plan, "PAID", with the reason "damage: BRAKES, taken from the deposit"
    And 25.00 EUR of my deposit is refunded

  @SCRUM-962
  Scenario: For plan bikes the deposit pays first; the rest is charged to the user
    Given I have a paid "MONTH" plan of an "E_BIKE"
    And my plan ended and its bike is docked at a terminal
    And I confirm the end of my plan
    When the operator inspects the bike and finds "FRAME"
    Then I have a fine of 50.00 EUR for my plan, "PAID", with the reason "damage: FRAME, taken from the deposit"
    And I have a fine of 70.00 EUR for my plan, "UNPAID", with the reason "damage: FRAME"
    And I can pay the 70.00 EUR fine with my card
    And my deposit is forfeited, with nothing refunded

  @SCRUM-964
  Scenario: The fine of a short-use bike goes to the user of its last ride
    Given I rode a short-use bike and docked it
    When the operator inspects the bike and finds "WHEEL"
    Then I have a fine of 40.00 EUR for my ride, "UNPAID", with the reason "damage: WHEEL"

  @SCRUM-961
  Scenario: The same damage is never fined twice
    Given I rode a short-use bike and docked it
    And the operator inspects the bike and finds "WHEEL"
    When the operator inspects the bike again and finds "WHEEL"
    Then the inspection is refused because "the return was already inspected"
    And I have 1 fine

  @SCRUM-963
  Scenario: A returned plan bike goes back into service only after its inspection
    Given I have a paid "MONTH" plan of an "E_BIKE"
    And my plan ended and its bike is docked at a terminal
    And I confirm the end of my plan
    When the operator activates the returned bike without inspecting it
    Then the activation is refused with "the returned bike was not inspected yet"

  @SCRUM-960
  Scenario: Only items of the price list can be recorded
    Given I rode a short-use bike and docked it
    When the operator inspects the bike and finds "SEAT"
    Then the inspection is refused with "unknown damage item: SEAT"
    And I have no fine
