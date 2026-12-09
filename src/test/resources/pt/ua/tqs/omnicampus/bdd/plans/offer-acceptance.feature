@SCRUM-56
Feature: SCRUM-56 Accept or decline an offer

  Scenario: Offer created
    Given I am first in the waiting list
    When a plan bike of the type I asked for becomes free
    Then I receive an offer valid for 48 hours
    And the bike state is "RESERVED"

  Scenario: Accept the offer
    Given I have a valid offer
    When I accept it and pay the plan
    Then my plan is "ACTIVE"

  Scenario: Offer expires
    Given I received an offer 48 hours ago and did not answer
    When the waiting list is processed for a new request
    Then my request is "EXPIRED"
    And the next applicant receives the offer

  Scenario: Decline the offer
    Given I have a valid offer
    When I decline it
    Then the next applicant receives the offer
