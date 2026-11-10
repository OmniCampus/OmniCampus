Feature: OmniCampus Acceptance Harness & Security

  Scenario: OmniCampus node status is verifiable
    Given a campus node with status "OPERATIONAL"
    Then the campus node status is "OPERATIONAL"

  Scenario: Authenticated user receives valid JWT role
    Given a user registered with role "ROLE_OPERATOR"
    When the user requests an authentication token
    Then the generated token belongs to role "ROLE_OPERATOR"
