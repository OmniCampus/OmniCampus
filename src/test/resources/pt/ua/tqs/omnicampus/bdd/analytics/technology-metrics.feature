@SCRUM-85
Feature: SCRUM-85 Technology metrics

  # BR-34: the metrics are computed from what the platform recorded, never typed in. "I" am the client manager.

  @SCRUM-918
  Scenario: API latency and error rate for the last hour and the last day
    Given the terminal map was loaded 5 times
    When I open the technology metrics
    Then I see the p50 and p95 latency and the share of 5xx for the last hour and the last day

  @SCRUM-919
  Scenario: Telemetry lag and bikes with stale telemetry
    Given I read the technology metrics
    And a bike reported a reading taken 2 seconds earlier
    And a bike last reported 10 minutes ago
    When I open the technology metrics
    Then the telemetry lag of the last hour is at least 2 seconds
    And one more bike has stale telemetry

  @SCRUM-921
  Scenario: The same metrics are exposed for scraping
    Given the terminal map was loaded 1 times
    When the metrics are scraped from the platform
    Then they include the request latency, the telemetry lag and the bikes with stale telemetry

  @SCRUM-920
  Scenario: The figures are checked against the SLOs
    Given the terminal map was loaded 1 times
    When I open the technology metrics
    Then I see the SLOs with their targets
      | id   | target                                 |
      | SLO1 | p95 of POST /api/reservations < 500 ms |
      | SLO2 | p95 of GET /api/terminals < 300 ms     |
      | SLO3 | share of 5xx responses < 1 %           |
      | SLO5 | p95 of the telemetry lag < 5 s         |
    And the SLO2 figure is the p95 of the terminal map, and says whether it is met
