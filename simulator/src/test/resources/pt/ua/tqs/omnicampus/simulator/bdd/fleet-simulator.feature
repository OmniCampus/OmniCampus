@SCRUM-80
Feature: SCRUM-80 Fleet telemetry simulator

  Scenario: Periodic telemetry
    Given the simulator runs with a fleet of 20 bikes
    When 10 seconds elapse
    Then at least one message was published for each bike
    And each message has bike id, timestamp, battery, charging flag, position or terminal, and lock state

  Scenario: Battery drains in use and charges when docked
    Given a simulated bike that is moving
    When simulated time advances
    Then its battery decreases
    And when it is docked at a terminal its battery increases until 100%

  Scenario: Fault events
    Given the simulator is configured with a fault probability
    When a fault occurs on a bike
    Then a fault event is published with a fault code

  # Needs the platform to keep the last known bike state, which arrives with SCRUM-81.
  # Until then it is checked by hand with docker compose (simulator/README.md).
  @manual
  Scenario: Own container
    When the simulator container is stopped
    Then the platform keeps serving requests with the last known bike state
