@SCRUM-66
Feature: SCRUM-66 Role-based access

  @SCRUM-100
  Scenario Outline: Access by role
    Given I am logged in with the role "<role>"
    When I call an endpoint of the "<area>" area
    Then the response status is <status>

    Examples:
      | role            | area      | status  |
      | END_USER        | operator  | 403     |
      | OPERATOR        | operator  | 200     |
      | TECHNICIAN      | client    | 403     |
      | CLIENT_MANAGER  | client    | 200     |
      | ADMIN           | admin     | 200     |

  @SCRUM-101
  Scenario: Anonymous request
    Given I am not logged in
    When I call any protected endpoint
    Then the response status is 401

  @SCRUM-102
  Scenario: A user cannot read another user's data
    Given I am logged in as an end user
    When I request the reservations of another user
    Then the response status is 403
