@SCRUM-59
Feature: SCRUM-59 Fine for repeated no-shows

  @SCRUM-968
  Scenario: The third no-show within 30 days is fined
    Given the no-show fine is 2.00 EUR from the third no-show in 30 days, and the second warns
    When I miss 3 reservations in a row
    Then my no-show fine is 2.00 EUR
    And the user is warned about the no-shows

  @SCRUM-966
  Scenario: Each no-show after the third in the window is fined
    Given the no-show fine is 2.00 EUR from the third no-show in 30 days, and the second warns
    When I miss 3 reservations in a row
    And I pay my fines
    And I miss 1 reservation in a row
    Then my no-show fines are 2 of 2.00 EUR

  @SCRUM-969
  Scenario: The second no-show warns the user without a fine
    When I miss 2 reservations in a row
    Then no fine is created
    And the user is warned about the no-shows

  @SCRUM-967
  Scenario: The first no-show does not warn the user yet
    When I miss 1 reservation in a row
    Then no fine is created
    And the user is not warned about the no-shows

  @SCRUM-970
  Scenario: Cancelling before the start time is never a no-show
    When I cancel 3 reservations before their start
    Then no fine is created
    And the user is not warned about the no-shows
