@SCRUM-77
Feature: SCRUM-77 Assign a ticket to a technician

  @SCRUM-160
  Scenario: Assign a ticket
    Given an open ticket with no assignee
    When I assign it to the technician "Bruno Matias"
    Then the ticket status is "ASSIGNED"
    And it appears in that technician's work list

  @SCRUM-159
  Scenario: Assignee must be a technician
    When I assign a ticket to a user without the role "TECHNICIAN"
    Then the operation is rejected
