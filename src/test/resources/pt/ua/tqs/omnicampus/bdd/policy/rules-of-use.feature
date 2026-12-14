@SCRUM-84
Feature: SCRUM-84 Define the rules of use

  @SCRUM-958
  Scenario: Change the maximum short reservation
    Given the maximum short reservation is 120 minutes
    When I reserve a 100-minute period
    And I set the maximum short reservation to 90 minutes
    Then a new 100-minute reservation is rejected
    And the earlier reservation still ends when it was confirmed

  @SCRUM-959
  Scenario: Restrict a bike type to a user group
    When I allow "CARGO_BIKE" only for the group "STAFF"
    Then a student does not see cargo bikes and cannot reserve or ride one

  @SCRUM-956
  Scenario: Set plan prices and semester dates
    Given a user has a SEMESTER plan at the current price
    And the semester ends on 2027-07-31
    When I set the "SEMESTER" plan to "55.00" EUR and the semester end to 2027-02-05
    Then new plans use the new price and end date
    And active plans keep the price they paid

  @SCRUM-955
  Scenario Outline: Invalid values
    When I set the "<rule>" to "<value>"
    Then the change is rejected with a validation error

    Examples:
      | rule                      | value |
      | maximum short reservation | 0     |
      | deposit                   | -5    |
      | overtime fine per block   | -1    |
      | terminal allowed capacity | 99    |

  @SCRUM-957
  Scenario: Changes are audited
    When I change any rule
    Then the old value, the new value, my name and the time are recorded
