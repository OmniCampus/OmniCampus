@SCRUM-86
Feature: SCRUM-86 Follow or leave the waiting list

  Scenario: My status and position
    When I am first in the waiting list
    Then I see my request "WAITING" in position 1
    And the applicant behind me is in position 2

  Scenario: Leave the list while waiting
    Given I am first in the waiting list
    When I leave the waiting list
    Then my request is "WITHDRAWN"
    And the applicant behind me is in position 1

  Scenario: Leave the list with an open offer
    Given I have a valid offer
    When I leave the waiting list
    Then my request is "WITHDRAWN"
    And the next applicant receives the offer
