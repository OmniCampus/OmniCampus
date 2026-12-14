@SCRUM-55
Feature: SCRUM-55 Waiting list ordered by priority rules

  @SCRUM-1013
  Scenario Outline: Priority tier of an applicant
    Given an applicant whose verified profile is "<profile>"
    When the request is registered
    Then it is placed in the priority tier <tier>

    Examples:
      | profile                                   | tier |
      | student with reduced mobility             | 1    |
      | student with a social support grant       | 1    |
      | student living more than 3 km from campus | 2    |
      | other student                             | 3    |
      | staff member                              | 4    |

  @SCRUM-1015
  Scenario: Lower tier is served first
    Given a tier 3 request made on Monday
    And a tier 2 request made on Tuesday
    When a plan bike becomes free
    Then the tier 2 applicant receives the offer

  @SCRUM-1011
  Scenario: First come, first served within a tier
    Given two tier 2 requests, made at 09:00 and at 09:05
    When a plan bike becomes free
    Then the applicant from 09:00 receives the offer

  @SCRUM-1014
  Scenario: Longer plans do not jump the queue
    Given a tier 2 request for a "MONTH" plan made at 09:00
    And a tier 2 request for a "YEAR" plan made at 09:05
    When a plan bike becomes free
    Then the applicant from 09:00 receives the offer

  @SCRUM-1012
  Scenario: No bike of the requested type
    Given the only free plan bike is a "CARGO_BIKE"
    And the first applicant asked for an "E_BIKE"
    When the waiting list is processed
    Then that applicant keeps their position and receives no offer
