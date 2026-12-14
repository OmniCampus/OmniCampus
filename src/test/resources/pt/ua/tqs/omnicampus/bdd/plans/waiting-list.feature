@SCRUM-54
Feature: SCRUM-54 Join the waiting list

  @SCRUM-161
  Scenario: Join the list
    Given no plan bike of type "E_BIKE" is free
    When I ask for a "SEMESTER" plan with an "E_BIKE"
    Then my request is registered with the status "WAITING"
    And I am shown my position in the list

  @SCRUM-162
  Scenario: One request per user
    Given I already have a waiting request
    When I ask for another plan
    Then the request is rejected

  @SCRUM-167
  Scenario: User with unpaid fines cannot join the waiting list
    Given I have an unpaid fine
    When I ask for a plan
    Then the request is rejected until the fine is paid
