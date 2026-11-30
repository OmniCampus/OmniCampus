# reservations/short-reservations Specification

## Purpose

Let an end user hold an available bike for a short period, so a bike is waiting for them, while keeping one bike for one user and one active reservation per user (SCRUM-45; BR-04, BR-06, BR-07, BR-08).

## Requirements

### Requirement: Reserve an available bike for a period

An end user SHALL be able to reserve a bike that is available for short use for a period with a start and an end; the reservation SHALL be confirmed and the bike SHALL become RESERVED at once.

#### Scenario: Successful reservation
- **GIVEN** an available e-bike at the terminal "Library"
- **AND** the maximum short reservation is 120 minutes
- **WHEN** I reserve it from 14:00 to 15:30 today
- **THEN** the reservation is confirmed
- **AND** the bike state is "RESERVED"

#### Scenario: Bike not available
- **GIVEN** a bike that is in maintenance, already reserved, held for rental plans or without fresh telemetry
- **WHEN** I reserve it
- **THEN** the reservation is rejected with the message "bike is no longer available"

#### Scenario: Unknown bike
- **WHEN** I reserve a bike id that does not exist
- **THEN** the request fails with 404

### Requirement: Maximum duration

A reservation SHALL last at most the configured maximum duration (120 minutes by default); a longer period SHALL be rejected with the message "maximum duration exceeded".

#### Scenario: Period longer than the maximum
- **GIVEN** the maximum short reservation is 120 minutes
- **WHEN** I reserve a bike from 14:00 to 17:00
- **THEN** the reservation is rejected with the message "maximum duration exceeded"

#### Scenario: Period exactly at the maximum
- **WHEN** I reserve a bike for exactly 120 minutes
- **THEN** the reservation is confirmed

### Requirement: No period in the past

A reservation SHALL NOT start before the current minute, and its end SHALL be after its start; a request whose end is not after its start SHALL fail as invalid input.

#### Scenario: Period in the past
- **WHEN** I reserve a bike for a period that starts in the past
- **THEN** the reservation is rejected

#### Scenario: End before start
- **WHEN** I reserve a bike for a period that ends before it starts
- **THEN** the request fails with 400

### Requirement: One active reservation per user

A user SHALL have at most one active reservation or ride at a time, also when two requests of the same user arrive together.

#### Scenario: One active reservation per user
- **GIVEN** I already have an active reservation or ride
- **WHEN** I reserve another bike
- **THEN** the reservation is rejected

### Requirement: One active reservation per bike

A bike SHALL have at most one active reservation or ride at a time, even under concurrent requests; every request that loses SHALL be rejected with the message "bike is no longer available".

#### Scenario: Two users reserve the same bike at the same time
- **GIVEN** a single available e-bike at the terminal "Library"
- **WHEN** two users reserve it concurrently
- **THEN** exactly one reservation is confirmed
- **AND** the other user is told the bike is no longer available

#### Scenario: Many users reserve the same bike at once
- **GIVEN** a single available e-bike
- **WHEN** 20 users reserve it at the same moment
- **THEN** exactly one reservation is confirmed and the others are rejected

### Requirement: Only end users reserve

Only end users SHALL create reservations; anonymous requests SHALL get 401 and other roles 403. A user SHALL see only their own reservations, and an admin SHALL be able to list any user's.

#### Scenario: Other roles cannot reserve
- **WHEN** an operator, a technician, a client manager or an admin tries to reserve a bike
- **THEN** the request is refused with 403

#### Scenario: My reservations
- **GIVEN** I have a confirmed reservation
- **WHEN** I list my reservations
- **THEN** it is listed with its bike, period and status
