# fleet/bike-availability Specification

## Purpose

Decide which bikes are offered to end users for short reservations and rides (BR-04), so the terminal list and the reservations only count bikes that can really be taken.

## Requirements

### Requirement: Only bikes with fresh telemetry are available

A bike SHALL be available for short use only if it is AVAILABLE, belongs to the short-reservation pool, and its last telemetry is less than the configured age old (5 minutes by default); a bike that never sent telemetry SHALL NOT be available.

#### Scenario: Recent telemetry
- **GIVEN** an AVAILABLE short-use bike whose last telemetry is 4 minutes 59 seconds old
- **WHEN** an end user lists the terminals
- **THEN** the bike is counted as available at its terminal

#### Scenario: Telemetry exactly at the limit
- **GIVEN** an AVAILABLE short-use bike whose last telemetry is exactly 5 minutes old
- **WHEN** an end user lists the terminals
- **THEN** the bike is not counted as available

#### Scenario: No telemetry yet
- **GIVEN** an AVAILABLE short-use bike that never sent telemetry
- **WHEN** an end user lists the terminals
- **THEN** the bike is not counted as available
