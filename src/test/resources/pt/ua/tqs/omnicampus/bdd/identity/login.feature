@SCRUM-65
Feature: SCRUM-65 Log in and log out

  Background:
    Given I am registered with "ines.carvalho@uvs.example"

  @SCRUM-94
  Scenario: Successful login
    When I log in with the correct password
    Then I receive an access token
    And I am taken to the home page for my role

  @SCRUM-93
  Scenario: Wrong password
    When I log in with a wrong password
    Then the login is rejected with a generic "invalid credentials" message

  @SCRUM-95
  Scenario: Disabled account
    Given my account was disabled by an admin
    When I log in with the correct password
    Then the login is rejected
