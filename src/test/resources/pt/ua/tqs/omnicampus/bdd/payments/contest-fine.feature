@SCRUM-63
Feature: SCRUM-63 Contest a fine

  @SCRUM-1043
  Scenario: Contest a fine within 7 days
    Given I was fined 7 days ago
    When I contest the fine with the reason "the dock was full"
    Then my contest is "PENDING"

  @SCRUM-1041
  Scenario: Too late to contest
    Given I was fined 8 days ago
    When I contest the fine with the reason "the dock was full"
    Then the contest is rejected with the message "fine can no longer be contested"

  @SCRUM-1042
  Scenario: A contested fine does not block me
    Given I have an unpaid fine
    When I contest the fine with the reason "the dock was full"
    Then I can start a ride while it is under review

  @SCRUM-1039
  Scenario: Contest of an unpaid fine accepted
    Given I have contested an unpaid fine
    When the client manager accepts it with the reply "the dock was full indeed"
    Then the fine is "CANCELLED"
    And I can read the reply "the dock was full indeed"

  @SCRUM-1044
  Scenario: Contest of a paid fine accepted
    Given I have contested a paid fine
    When the client manager accepts it with the reply "the dock was full indeed"
    Then the fine is "REFUNDED"
    And its amount is refunded to my card

  @SCRUM-1040
  Scenario: Contest rejected
    Given I have contested an unpaid fine
    When the client manager rejects it with the reply "there were free docks"
    Then the fine is "UNPAID"
    And I can read the reply "there were free docks"
