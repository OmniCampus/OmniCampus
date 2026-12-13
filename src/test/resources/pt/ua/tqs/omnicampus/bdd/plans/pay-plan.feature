@SCRUM-52
Feature: SCRUM-52 Pay the plan and its deposit

  # BR-14: a plan becomes active only after its price and its refundable deposit are paid, in one charge. The
  # simulated payment gateway (SCRUM-61) answers by test card: "tok_visa" is authorised, "tok_declined" is declined,
  # and "tok_timeout_once" is charged but not answered the first time.

  @SCRUM-1022
  Scenario: Payment authorised
    Given the "SEMESTER" plan costs 60.00 EUR and the deposit is 50.00 EUR
    And a plan bike of type "E_BIKE" is free
    When I confirm the plan and the payment gateway authorises 110.00 EUR
    Then the plan is "ACTIVE"
    And a deposit of 50.00 EUR is recorded as held

  @SCRUM-1020
  Scenario: Payment declined
    Given a plan bike of type "E_BIKE" is free
    When I confirm the plan and the payment gateway declines the payment
    Then the plan is not activated
    And the bike stays reserved for me until my offer or subscription expires

  @SCRUM-1023
  Scenario: Gateway does not answer
    Given a plan bike of type "E_BIKE" is free
    And the payment gateway does not answer
    When I confirm the plan
    Then I am told to try again later
    And a retry never charges me twice

  @SCRUM-1021
  Scenario: Deposit refunded at the end, once the returned bike is inspected
    Given a plan bike of type "E_BIKE" is free
    And my plan ended and the bike was returned with no unpaid fines
    When the plan is closed
    And the operator inspects the bike and finds no damage
    Then the deposit of 50.00 EUR is refunded
