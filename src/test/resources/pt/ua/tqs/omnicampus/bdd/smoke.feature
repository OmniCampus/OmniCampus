Feature: OmniCampus Acceptance Harness & Security

  @SCRUM-92
  Scenario: Authenticated user receives valid JWT role
    Given a user registered with role "OPERATOR"
    When the user requests an authentication token
    Then the generated token belongs to role "OPERATOR"
