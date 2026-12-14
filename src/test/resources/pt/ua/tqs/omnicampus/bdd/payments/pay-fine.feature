@SCRUM-61
Feature: SCRUM-61 Pay a fine

  # The payment gateway is the simulated one; its test cards decide the answer: "tok_visa" is authorised,
  # "tok_declined" is declined, and "tok_timeout_once" is charged but not answered the first time.

  @SCRUM-979
  Scenario: Fine charged automatically
    Given I have a card registered with the payment gateway
    When a fine of 1.50 EUR is created
    Then the gateway is asked to charge 1.50 EUR
    And the fine is "PAID" when the charge is authorised

  @SCRUM-978
  Scenario: Charge declined
    When the payment gateway declines the charge of a fine
    Then the fine is "UNPAID"
    And it appears in my dashboard with a pay action

  @SCRUM-980
  Scenario: Retry after a timeout
    Given the first payment attempt of a fine timed out
    When I pay the fine again
    Then I am charged only once
