@SCRUM-81
Feature: SCRUM-81 Ingest telemetry through a single adapter

  @SCRUM-126
  Scenario: Bike state follows telemetry
    Given a registered bike "UVS-0042"
    When a message reports battery 64% docked at "Library"
    Then the bike shows battery 64% at the terminal "Library"

  @SCRUM-124
  Scenario: Unknown bike
    When a message arrives for a bike that is not registered
    Then it is discarded and counted as rejected

  @SCRUM-127
  Scenario: Malformed message
    When a message with an invalid payload arrives
    Then it is discarded without stopping the ingestion of other messages

  @SCRUM-128
  Scenario: Out-of-order message
    Given the bike's last telemetry is from 10:00:30
    When a message from 10:00:10 arrives
    Then the bike state is not changed

  @SCRUM-125
  Scenario: Adapter can be replaced
    Given the business logic depends only on the telemetry port
    When the MQTT adapter is replaced by an in-memory adapter in tests
    Then the same business scenarios pass unchanged
