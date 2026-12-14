@SCRUM-78
Feature: SCRUM-78 Work on and close a ticket

  @SCRUM-988
  Scenario: Work list ordered by deadline
    Given I have 3 assigned tickets
    When I open my work list
    Then the tickets are ordered by SLA deadline, the nearest first

  @SCRUM-991
  Scenario: Close a ticket
    Given a ticket assigned to me
    When I close it with the resolution "brake pads replaced"
    Then the ticket is "CLOSED" and the time to repair is recorded
    And the bike is "AVAILABLE" if it has no other open ticket

  @SCRUM-989
  Scenario: Another open ticket keeps the bike out of service
    Given a ticket assigned to me and another open ticket on the same bike
    When I close it with the resolution "brake pads replaced"
    Then the ticket is "CLOSED" and the time to repair is recorded
    And the bike is "MAINTENANCE" with another ticket still open

  @SCRUM-990
  Scenario: Ticket of another technician
    When I try to close a ticket assigned to another technician
    Then the operation is rejected
