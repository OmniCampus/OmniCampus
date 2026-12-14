@SCRUM-58
Feature: SCRUM-58 Late-return fine on rental plans

  @SCRUM-1000
  Scenario Outline: The late-return fine is taken from the deposit and capped by it
    Given the deposit is 50.00 EUR and the late-return fine is 2.00 EUR per day
    And a monthly plan of a plan bike starting on "2026-03-01"
    When the plan bike is <days> days late
    Then the late-return fine is <fine> EUR and the refund is <refund> EUR

    Examples:
      | days | fine  | refund |
      | 0    | 0.00  | 50.00  |
      | 1    | 2.00  | 48.00  |
      | 10   | 20.00 | 30.00  |
      | 25   | 50.00 | 0.00   |
      | 40   | 50.00 | 0.00   |

  @SCRUM-1001
  Scenario: A plan bike 30 days late forfeits the deposit and is flagged for the operator
    Given the deposit is 50.00 EUR and the late-return fine is 2.00 EUR per day
    And a monthly plan of a plan bike starting on "2026-03-01"
    When the plan bike is 30 days late and the daily job runs
    Then the deposit is forfeited
    And the plan is flagged "NOT_RETURNED" for the operator
    And my fines list a late-return fine of 50.00 EUR
