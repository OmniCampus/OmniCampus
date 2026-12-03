@SCRUM-64
Feature: SCRUM-64 Register with institutional email

  @SCRUM-99
  Scenario: Successful registration
    Given no account exists for "ines.carvalho@uvs.example"
    When I register with that email, my full name and a valid password
    Then my account is created with the role "END_USER"
    And I can log in with those credentials

  @SCRUM-97
  Scenario: Email already registered
    Given an account already exists for "ines.carvalho@uvs.example"
    When I register again with that email
    Then the registration is rejected with the message "email already in use"

  @SCRUM-98
  Scenario: Email outside the allowed domains
    Given the client only allows the email domain "uvs.example"
    When I register with "someone@other.example"
    Then the registration is rejected with the message "email domain not allowed"
