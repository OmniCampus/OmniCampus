@SCRUM-69
Feature: SCRUM-69 Manage accounts and roles

  # BR-02: each feature is available only to the roles allowed to use it. "I" am a platform admin; the accounts are
  # registered through the API, so they start as END_USER.

  Background:
    Given I am a platform admin

  @SCRUM-913
  Scenario: Search accounts by name or email
    Given "Leonor Batista" registered an account
    When I search the accounts for "leonor batista"
    Then I see her account with the role "END_USER" and the status enabled
    When I search the accounts for her email
    Then I see her account with the role "END_USER" and the status enabled

  @SCRUM-911
  Scenario Outline: Assign a staff role
    Given "Leonor Batista" registered an account
    When I change her role to "<role>"
    Then she logs in with the role "<role>"

    Examples:
      | role           |
      | OPERATOR       |
      | TECHNICIAN     |
      | CLIENT_MANAGER |
      | ADMIN          |

  @SCRUM-912
  Scenario: A disabled account cannot log in and its token is refused
    Given "Leonor Batista" registered an account and logged in
    When I disable her account
    Then she cannot log in, with the message "invalid credentials"
    And the token she had is no longer accepted

  @SCRUM-916
  Scenario: A new role ends the sessions of the old one
    Given "Leonor Batista" registered an account and logged in
    When I change her role to "OPERATOR"
    Then the token she had is no longer accepted
    And she logs in with the role "OPERATOR"

  @SCRUM-915
  Scenario: There is always at least one enabled admin
    Given I am the only enabled admin
    When I try to change my own role to "OPERATOR"
    Then it is rejected with "there must be at least one enabled admin"
    When I try to disable my own account
    Then it is rejected with "there must be at least one enabled admin"

  @SCRUM-914
  Scenario: Every role or status change records who made it and when
    Given "Leonor Batista" registered an account
    When I change her role to "TECHNICIAN"
    And I disable her account
    Then her account history shows both changes, made by me
