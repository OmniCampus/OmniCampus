@SCRUM-57
Feature: SCRUM-57 Overtime fine on short rides

  @SCRUM-971
  Scenario Outline: Fine per started block of 15 minutes
    Given the overtime fine is 0.50 EUR per started 15 minutes, capped at 10.00 EUR
    When a ride ends with <minutes> minutes of overtime
    Then the user is fined <amount> EUR

    Examples:
      | minutes | amount |
      | 1       | 0.50   |
      | 15      | 0.50   |
      | 16      | 1.00   |
      | 300     | 10.00  |
      | 301     | 10.00  |

  @SCRUM-972
  Scenario: No fine at the end of the allowed time
    When a ride ends with 0 minutes of overtime
    Then no fine is created

  @SCRUM-973
  Scenario: No fine without overtime
    When a ride ends within the allowed time
    Then no fine is created

  @SCRUM-974
  Scenario: Fine after the reserved time
    When a ride from a reservation ends 20 minutes after the reserved period
    Then the user is fined 1.00 EUR
