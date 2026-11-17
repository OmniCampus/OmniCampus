"""Single source of the product backlog.

Generates epics-and-user-stories.md and jira-import.csv in this folder:

    python3 docs/requirements/generate_backlog.py
"""
import csv
from pathlib import Path

OUT = Path(__file__).resolve().parent

# (id, name, description, origin)  origin: "team" = discussed by the team, "core" = required by the
# common MVP core of the assignment, to be confirmed by the team.
EPICS = [
    ("EP-1", "Bike and terminal map",
     "End users see on a map the terminals of the campus, the bikes available at each one, their battery "
     "and the free docks.", "team"),
    ("EP-2", "Bike reservation",
     "End users reserve bikes: short reservations between terminals, and rental plans that keep a bike "
     "reserved for one month, a semester or a year. Terminals charge the docked bikes. Rental plans are "
     "allocated through a waiting list with priority rules when bikes are scarce.", "team"),
    ("EP-3", "Fines",
     "Fines for late returns, overtime, repeated no-shows and damage, paid through a payment sandbox; "
     "unpaid fines block new reservations.", "team"),
    ("EP-4", "User accounts",
     "Registration, authentication, role-based access, the priority profile used by the waiting list, "
     "and the user's own activity dashboard.", "team"),
    ("EP-5", "Fleet and terminal management",
     "The operator registers terminals and bikes, drives the bike lifecycle and follows the fleet on a "
     "dashboard.", "core"),
    ("EP-6", "Maintenance and SLA",
     "Maintenance tickets with an SLA deadline, assigned to technicians and tracked until the bike is "
     "back in service.", "core"),
    ("EP-7", "Fleet telemetry integration",
     "A separate fleet simulator emits telemetry (battery, charging, position, lock, faults); the "
     "platform consumes it through one replaceable adapter.", "core"),
    ("EP-8", "Client backoffice: rules and KPIs",
     "The university's Mobility Office defines the rules of use, plan prices and fine amounts, and "
     "follows business KPIs and technology metrics.", "core"),
]

# Features inside EP-2, as discussed by the team; exported to Jira as labels.
FEATURES = {
    "short": "Short reservations",
    "charging": "Charging terminals",
    "plans": "Rental plans",
    "waitlist": "Waiting list with priority",
}

S = []


def story(sid, epic, title, role, want, so_that, points, prio, it, criteria, feature=None):
    S.append(dict(id=sid, epic=epic, title=title, role=role, want=want, so_that=so_that,
                  points=points, prio=prio, it=it, criteria=criteria, feature=feature))


# ---------------------------------------------------------------- EP-1 map
story("US-01", "EP-1", "Find available bikes per terminal", "end user",
      "to see how many bikes are available at each terminal, filtered by type",
      "I know where to go to get one", 3, "Must", "I2", """
Scenario: Availability per terminal
Given the terminal "Library" has 3 available e-bikes and 1 e-bike in maintenance
When I search for available bikes
Then the terminal "Library" shows 3 available e-bikes

Scenario: Filter by bike type
Given the terminal "Residences" has 2 available e-bikes and 1 available cargo bike
When I filter by the type "CARGO_BIKE"
Then the terminal "Residences" shows 1 available bike

Scenario: Bikes nobody can take are not counted
Given a bike that is reserved, in use, in maintenance, retired or held by a rental plan
When I search for available bikes
Then that bike is not counted as available
""")

story("US-02", "EP-1", "Terminals on a map", "end user",
      "to see the terminals of the campus on a map, with their available bikes and free docks",
      "I can choose the terminal that suits my trip at a glance", 5, "Must", "I3", """
Scenario: Terminals are shown at their location
Given 5 active terminals
When I open the map
Then I see 5 markers, each at its terminal's location
And each marker shows the number of available bikes and of free docks

Scenario: Empty and full terminals stand out
Given the terminal "Train Station" has no available bike
And the terminal "Engineering" has no free dock
When I open the map
Then "Train Station" is marked as empty and "Engineering" as full

Scenario: The map follows the fleet
Given I have the map open
When a bike is returned to the terminal "Library"
Then the counts of "Library" are updated within 30 seconds

Scenario: Inactive terminals are hidden
Given the terminal "Sports Complex" was deactivated by the operator
When I open the map
Then "Sports Complex" is not shown
""")

story("US-03", "EP-1", "Terminal details", "end user",
      "to open a terminal and see each bike there with its type and battery",
      "I pick a bike with enough charge for my trip", 3, "Should", "I4", [
          "Selecting a terminal lists its bikes with type, battery level and whether each one is charging or available.",
          "Bikes below the reservation threshold are shown as charging, with no reserve action.",
          "The list shows the number of free docks.",
          "The details are reachable from the map and from the list view (accessible without the map).",
      ])

story("US-04", "EP-1", "Nearest terminal with a bike or a free dock", "end user",
      "to find the nearest terminal with an available bike, or with a free dock",
      "I do not walk to an empty or full terminal", 3, "Should", "I4", [
          "Given my location (or a chosen terminal), the terminals are ordered by distance.",
          "I can ask for the nearest terminal with an available bike of a given type, or with a free dock.",
          "When ending a ride at a full terminal is refused, the nearest terminals with free docks are suggested (US-07).",
          "If location is not shared, the user chooses the starting terminal instead.",
      ])

# ---------------------------------------------------------------- EP-2 reservation: short
story("US-05", "EP-2", "Reserve a bike for a period", "end user",
      "to reserve a bike at a terminal for a period of time",
      "I am sure a bike is waiting for me", 5, "Must", "I2", """
Scenario: Successful reservation
Given an available e-bike at the terminal "Library"
And the maximum short reservation is 120 minutes
When I reserve it from 14:00 to 15:30 today
Then the reservation is confirmed
And the bike state is "RESERVED"

Scenario: Period longer than the maximum
Given the maximum short reservation is 120 minutes
When I reserve a bike from 14:00 to 17:00
Then the reservation is rejected with the message "maximum duration exceeded"

Scenario: Two users reserve the same bike at the same time
Given a single available e-bike at the terminal "Library"
When two users reserve it concurrently
Then exactly one reservation is confirmed
And the other user is told the bike is no longer available

Scenario: One active reservation per user
Given I already have an active reservation or ride
When I reserve another bike
Then the reservation is rejected

Scenario: Period in the past
When I reserve a bike for a period that starts in the past
Then the reservation is rejected
""", "short")

story("US-06", "EP-2", "Start a ride", "end user",
      "to start using a bike immediately, or to start the ride I reserved",
      "I can unlock the bike and go", 3, "Must", "I3", """
Scenario: Immediate use
Given an available e-bike at the terminal "Library"
And I have no active reservation or ride
When I start an immediate use of that bike
Then a ride starts now
And the bike state is "IN_USE"

Scenario: Start a reserved ride
Given I have a confirmed reservation that starts at 14:00
When I start the ride at 14:05
Then the bike state is "IN_USE"
And the ride must end by the end of the reserved period

Scenario: Bike reserved by someone else
Given a bike is reserved by another user
When I try to start a ride on it
Then the operation is rejected
""", "short")

story("US-07", "EP-2", "End a ride at a terminal", "end user",
      "to end my ride by docking the bike at a terminal",
      "the bike is free for others and my time stops counting", 5, "Must", "I3", """
Scenario: Return within the allowed time
Given I have a ride in progress that started 40 minutes ago
And the terminal "Engineering" has a free dock
When I end the ride at the terminal "Engineering"
Then the ride is closed with a duration of 40 minutes and no overtime
And the bike is docked at "Engineering"

Scenario: Return to a full terminal
Given the terminal "Engineering" has no free dock
When I end the ride at the terminal "Engineering"
Then the operation is rejected
And I am shown the nearest terminals with free docks

Scenario: Return after the allowed time
Given my ride had to end at 15:30
When I end it at 16:00 at a terminal with a free dock
Then the ride is closed with 30 minutes of overtime
And an overtime fine is created (US-17)
""", "short")

story("US-08", "EP-2", "Cancel a reservation and release no-shows", "end user",
      "to cancel a reservation I no longer need, and unused reservations to be released automatically",
      "bikes are not blocked for nothing", 3, "Should", "I4", [
          "I can cancel a reservation before its start time; the bike becomes available again.",
          "A reservation not started within 15 minutes of its start time expires and releases the bike.",
          "An expired reservation is recorded as NO_SHOW in my history and counts for the no-show fine (US-19).",
          "A ride in progress cannot be cancelled, only ended at a terminal.",
      ], "short")

# ---------------------------------------------------------------- EP-2 reservation: charging terminals
story("US-09", "EP-2", "Bikes charge while docked", "end user",
      "bikes to charge while they are docked at a terminal",
      "there is always a bike with enough battery at the terminal", 3, "Must", "I3", """
Scenario: Docked bike charges
Given a bike docked at the terminal "Library" with 30% of battery
When telemetry reports it charging for 30 minutes
Then the bike shows a higher battery level and the state "charging"

Scenario: Bike becomes available when charged enough
Given a docked bike with 15% of battery, not available for reservation
When telemetry reports its battery at 20%
Then the bike is available for reservation

Scenario: Dock that does not charge
Given a docked bike whose battery has not increased for 60 minutes while below 100%
Then the dock is flagged to the operator as "not charging"
""", "charging")

story("US-10", "EP-2", "Low-battery bikes cannot be reserved", "end user",
      "bikes with low battery not to be offered to me",
      "I do not run out of assistance in the middle of a ride", 2, "Must", "I3", """
Scenario Outline: Reservation threshold
Given the reservation threshold is 20% of battery
And an otherwise available e-bike reporting <battery>% of battery
When I search for available bikes
Then the bike is <listed>

Examples:
| battery | listed     |
| 19      | not listed |
| 20      | listed     |
| 21      | listed     |

Scenario: Battery drops after the search
Given a bike was listed as available
And telemetry then reports its battery at 15%
When I reserve it
Then the reservation is rejected with the message "battery too low"

Scenario: Stale telemetry
Given a bike has sent no telemetry for more than 5 minutes
When I search for available bikes
Then the bike is not listed
""", "charging")

# ---------------------------------------------------------------- EP-2 reservation: rental plans
story("US-11", "EP-2", "Subscribe to a rental plan", "end user",
      "to subscribe to a rental plan that keeps a bike reserved for me for one month, a semester or a year",
      "I have my own bike every day without buying one", 5, "Must", "I3", """
Scenario Outline: Plan end date
Given the current semester ends on 2027-02-05 and the academic year on 2027-07-31
And a plan bike of type "E_BIKE" is free
When I subscribe to the "<plan>" plan starting on 2026-11-20
Then my plan is active until the end of <end>

Examples:
| plan     | end        |
| MONTH    | 2026-12-19 |
| SEMESTER | 2027-02-05 |
| YEAR     | 2027-07-31 |

Scenario: The bike is reserved for me during the whole plan
Given I have an active plan with the bike "UVS-0042"
When the bike is docked at a terminal
Then it is not available to other users
And I can start a ride on it without a reservation

Scenario: One active plan per user
Given I have an active plan
When I subscribe to another plan
Then the subscription is rejected

Scenario: No plan bike is free
Given no plan bike of type "E_BIKE" is free
When I subscribe to a plan for an "E_BIKE"
Then I am placed in the waiting list (US-14)
""", "plans")

story("US-12", "EP-2", "Pay the plan and its deposit", "end user",
      "to pay the plan price and a refundable deposit when my plan starts",
      "the bike is assigned to me", 5, "Must", "I4", """
Scenario: Payment authorised
Given the "SEMESTER" plan costs 60.00 EUR and the deposit is 50.00 EUR
When I confirm the plan and the payment gateway authorises 110.00 EUR
Then the plan is "ACTIVE"
And a deposit of 50.00 EUR is recorded as held

Scenario: Payment declined
When I confirm the plan and the payment gateway declines the payment
Then the plan is not activated
And the bike stays reserved for me until my offer or subscription expires

Scenario: Gateway does not answer
Given the payment gateway does not answer
When I confirm the plan
Then I am told to try again later
And a retry never charges me twice

Scenario: Deposit refunded at the end
Given my plan ended and the bike was returned with no unpaid fines
When the plan is closed
Then the deposit of 50.00 EUR is refunded
""", "plans")

story("US-13", "EP-2", "Return the bike at the end of the plan", "end user",
      "to return my plan bike at a terminal when the plan ends, or renew the plan",
      "I only pay for the time I need", 3, "Should", "I5", [
          "I return the bike by docking it at any terminal with a free dock and confirming the end of the plan.",
          "I can end the plan early; there is no refund of the plan price, only of the deposit.",
          "I can renew the plan in the last 7 days if nobody with a higher priority is waiting for that bike type.",
          "A bike not returned by the end date generates a late-return fine (US-18).",
          "A returned bike is inspected by the operator before it goes back to plans or to short reservations.",
      ], "plans")

# ---------------------------------------------------------------- EP-2 reservation: waiting list
story("US-14", "EP-2", "Join the waiting list", "end user",
      "to join a waiting list when no bike is free for the plan I want",
      "I get a bike as soon as one is free, in a fair order", 3, "Must", "I3", """
Scenario: Join the list
Given no plan bike of type "E_BIKE" is free
When I ask for a "SEMESTER" plan with an "E_BIKE"
Then my request is registered with the status "WAITING"
And I am shown my position in the list

Scenario: One request per user
Given I already have a waiting request
When I ask for another plan
Then the request is rejected

Scenario: User with unpaid fines
Given I have an unpaid fine
When I ask for a plan
Then the request is rejected until the fine is paid
""", "waitlist")

story("US-15", "EP-2", "Waiting list ordered by priority rules", "client manager",
      "plan bikes to be offered according to the university's priority rules",
      "scarce bikes go first to those who need them most", 5, "Must", "I3", """
Scenario Outline: Priority tier of an applicant
Given an applicant whose verified profile is "<profile>"
When the request is registered
Then it is placed in the priority tier <tier>

Examples:
| profile                                   | tier |
| student with reduced mobility             | 1    |
| student with a social support grant       | 1    |
| student living more than 3 km from campus | 2    |
| other student                             | 3    |
| staff member                              | 4    |

Scenario: Lower tier is served first
Given a tier 3 request made on Monday
And a tier 2 request made on Tuesday
When a plan bike becomes free
Then the tier 2 applicant receives the offer

Scenario: First come, first served within a tier
Given two tier 2 requests, made at 09:00 and at 09:05
When a plan bike becomes free
Then the applicant from 09:00 receives the offer

Scenario: Longer plans do not jump the queue
Given a tier 2 request for a "MONTH" plan made at 09:00
And a tier 2 request for a "YEAR" plan made at 09:05
When a plan bike becomes free
Then the applicant from 09:00 receives the offer

Scenario: No bike of the requested type
Given the only free plan bike is a "CARGO_BIKE"
And the first applicant asked for an "E_BIKE"
When the waiting list is processed
Then that applicant keeps their position and receives no offer
""", "waitlist")

story("US-16", "EP-2", "Accept or decline an offer", "end user",
      "to receive an offer when my turn comes and accept it within a deadline",
      "a bike is not held for someone who lost interest", 5, "Must", "I4", """
Scenario: Offer created
Given I am first in the waiting list
When a plan bike of the type I asked for becomes free
Then I receive an offer valid for 48 hours
And the bike state is "RESERVED"

Scenario: Accept the offer
Given I have a valid offer
When I accept it and pay the plan (US-12)
Then my plan is "ACTIVE"

Scenario: Offer expires
Given I received an offer 48 hours ago and did not answer
When the waiting list is processed
Then my request is "EXPIRED"
And the next applicant receives the offer

Scenario: Decline the offer
Given I have a valid offer
When I decline it
Then the next applicant receives the offer
""", "waitlist")

story("US-46", "EP-2", "Follow or leave the waiting list", "end user",
      "to see my position in the waiting list and to leave it",
      "I know what to expect and can free my place", 2, "Could", "I5", [
          "I see my status (WAITING, OFFERED, ACTIVE, EXPIRED, WITHDRAWN) and my position among requests for the same bike type.",
          "I can leave the list while WAITING or OFFERED; those behind me move up one place.",
          "Leaving with an open offer releases the bike to the next applicant.",
      ], "waitlist")

# ---------------------------------------------------------------- EP-3 fines
story("US-17", "EP-3", "Overtime fine on short rides", "client manager",
      "rides that end after the reserved or allowed time to be fined",
      "users return shared bikes on time", 5, "Must", "I4", """
Scenario Outline: Fine per started block of 15 minutes
Given the overtime fine is 0.50 EUR per started 15 minutes, capped at 10.00 EUR
When a ride ends with <minutes> minutes of overtime
Then the user is fined <amount> EUR

Examples:
| minutes | amount |
| 0       | 0.00   |
| 1       | 0.50   |
| 15      | 0.50   |
| 16      | 1.00   |
| 300     | 10.00  |
| 301     | 10.00  |

Scenario: No fine without overtime
When a ride ends within the allowed time
Then no fine is created
""")

story("US-18", "EP-3", "Late-return fine on rental plans", "client manager",
      "plan bikes returned after the end of the plan to be fined, taken from the deposit",
      "bikes come back in time for the next person in the waiting list", 5, "Must", "I4", """
Scenario Outline: Fine per day of delay, limited to the deposit
Given a deposit of 50.00 EUR and a late-return fine of 2.00 EUR per day
When the plan bike is returned <days> days after the end of the plan
Then the fine is <fine> EUR
And <refund> EUR of the deposit are refunded

Examples:
| days | fine  | refund |
| 0    | 0.00  | 50.00  |
| 1    | 2.00  | 48.00  |
| 10   | 20.00 | 30.00  |
| 25   | 50.00 | 0.00   |
| 40   | 50.00 | 0.00   |

Scenario: Bike not returned
Given the plan bike is 30 days late
When the daily job runs
Then the deposit is forfeited
And the plan is flagged "NOT_RETURNED" for the operator
""")

story("US-19", "EP-3", "Fine for repeated no-shows", "client manager",
      "users who repeatedly reserve bikes and do not use them to be fined",
      "reservations stay honest at busy times", 2, "Should", "I4", [
          "The third NO_SHOW (US-08) within 30 days creates a 2.00 EUR fine; each further one in the same window also does.",
          "Cancelling before the start time never counts as a no-show.",
          "The user is warned after the second no-show in the window.",
          "The number of no-shows and the amount are client rules (US-44).",
      ])

story("US-20", "EP-3", "Damage fine", "service operator",
      "to fine a user when a bike comes back damaged by misuse",
      "repairs caused by misuse are not paid by everyone", 3, "Should", "I5", [
          "When inspecting a returned bike, the operator can record damage, choosing an item from the client's price list.",
          "The fine is linked to the ride or plan and to the user who had the bike last.",
          "For plan bikes the fine is taken from the deposit first; the rest is charged to the user.",
          "The user sees the reason and can contest the fine (US-23).",
      ])

story("US-21", "EP-3", "Pay a fine", "end user",
      "to pay my fines through the payment gateway",
      "I can use the service again", 5, "Must", "I4", """
Scenario: Fine charged automatically
Given I have a card registered with the payment gateway
When a fine of 1.50 EUR is created
Then the gateway is asked to charge 1.50 EUR
And the fine is "PAID" when the charge is authorised

Scenario: Charge declined
When the payment gateway declines the charge of a fine
Then the fine is "UNPAID"
And it appears in my dashboard with a pay action

Scenario: Retry after a timeout
Given the first payment attempt of a fine timed out
When I pay the fine again
Then I am charged only once
""")

story("US-22", "EP-3", "Unpaid fines block new reservations", "client manager",
      "users with unpaid fines not to start new reservations or plans",
      "fines are actually paid", 2, "Must", "I4", """
Scenario Outline: Blocked operations
Given I have an unpaid fine
When I try to <operation>
Then the operation is rejected with the message "unpaid fines"

Examples:
| operation               |
| reserve a bike          |
| start an immediate ride |
| subscribe to a plan     |
| join the waiting list   |

Scenario: Ride in progress is not interrupted
Given I am riding when one of my fines becomes unpaid
When I end the ride at a terminal
Then the ride ends normally

Scenario: Block lifted after payment
Given I paid all my fines
When I reserve a bike
Then the reservation is accepted
""")

story("US-23", "EP-3", "Contest a fine", "end user",
      "to contest a fine I think is wrong",
      "mistakes can be corrected", 3, "Could", "I5", [
          "I can contest a fine within 7 days, with a short reason.",
          "A contested fine does not block me while it is being reviewed.",
          "The client manager accepts (the fine is cancelled and refunded if paid) or rejects it, with a reply.",
      ])

# ---------------------------------------------------------------- EP-4 accounts
story("US-24", "EP-4", "Register with an institutional email", "member of the university community",
      "to create an account with my institutional email",
      "I can use the campus bike service", 3, "Must", "I2", """
Scenario: Successful registration
Given no account exists for "ines.carvalho@uvs.example"
When I register with that email, my full name and a valid password
Then my account is created with the role "END_USER"
And I can log in with those credentials

Scenario: Email already registered
Given an account already exists for "ines.carvalho@uvs.example"
When I register again with that email
Then the registration is rejected with the message "email already in use"

Scenario: Email outside the allowed domains
Given the client only allows the email domain "uvs.example"
When I register with "someone@other.example"
Then the registration is rejected with the message "email domain not allowed"
""")

story("US-25", "EP-4", "Log in and log out", "registered user",
      "to log in with my email and password",
      "only I can access my reservations, plans and fines", 2, "Must", "I2", """
Scenario: Successful login
Given I am registered with "ines.carvalho@uvs.example"
When I log in with the correct password
Then I receive an access token
And I am taken to the home page for my role

Scenario: Wrong password
When I log in with a wrong password
Then the login is rejected with a generic "invalid credentials" message

Scenario: Disabled account
Given my account was disabled by an admin
When I log in with the correct password
Then the login is rejected
""")

story("US-26", "EP-4", "Role-based access", "platform admin",
      "each feature to be reachable only by the roles allowed to use it",
      "users cannot see or change what is not theirs", 3, "Must", "I2", """
Scenario Outline: Access by role
Given I am logged in with the role "<role>"
When I call an endpoint of the "<area>" area
Then the response status is <status>

Examples:
| role           | area     | status |
| END_USER       | operator | 403    |
| OPERATOR       | operator | 200    |
| TECHNICIAN     | client   | 403    |
| CLIENT_MANAGER | client   | 200    |
| ADMIN          | admin    | 200    |

Scenario: Anonymous request
Given I am not logged in
When I call any protected endpoint
Then the response status is 401

Scenario: A user cannot read another user's data
Given I am logged in as an end user
When I request the reservations of another user
Then the response status is 403
""")

story("US-27", "EP-4", "Priority profile", "end user",
      "to declare the criteria that give me priority in the waiting list",
      "my situation is taken into account", 3, "Should", "I3", [
          "I can declare reduced mobility, a social support grant, or living more than 3 km from campus, and whether I am a student or staff.",
          "A declared criterion counts only after the client manager verifies it; until then I am in the tier of my unverified profile.",
          "The client manager sees pending declarations and accepts or rejects them, with a reason.",
          "Only the resulting tier is shown to the operator; the criteria themselves are visible only to me and the client manager.",
      ])

story("US-28", "EP-4", "My activity dashboard", "end user",
      "a dashboard with my reservations, rides, plan and fines",
      "I can follow what I used and what I paid", 3, "Must", "I4", [
          "Shows my active reservation or ride, with the time left before overtime starts.",
          "Shows my rental plan or waiting-list request, with the end date, position or offer deadline, and the deposit.",
          "Lists past rides with date, terminals, duration and fine, if any.",
          "Lists every payment, fine and refund with amount, reason and status.",
          "I only ever see my own data.",
      ])

story("US-29", "EP-4", "Manage accounts and roles", "platform admin",
      "to list accounts, change their role and enable or disable them",
      "staff get the right permissions and abusive accounts can be stopped", 3, "Should", "I5", [
          "The admin can search accounts by name or email and see role and status.",
          "The admin can assign OPERATOR, TECHNICIAN, CLIENT_MANAGER and ADMIN; END_USER is the default.",
          "A disabled account cannot log in and its existing tokens are no longer accepted.",
          "There is always at least one enabled admin.",
          "Every role or status change records who made it and when.",
      ])

# ---------------------------------------------------------------- EP-5 fleet management (core)
story("US-30", "EP-5", "Register a terminal", "service operator",
      "to register a terminal with its name, location and number of charging docks",
      "bikes can be docked there and users can find it", 3, "Must", "I2", """
Scenario: Register a terminal
When I register the terminal "Library" with 12 charging docks at a valid location
Then the terminal appears in the list with 12 free docks

Scenario: Duplicate name
Given the terminal "Library" exists
When I register another terminal named "Library"
Then the registration is rejected

Scenario: Invalid number of docks
When I register a terminal with 0 docks
Then the registration is rejected with a validation error

Scenario: Terminal with bikes cannot be deactivated
Given the terminal "Library" holds 3 bikes
When I deactivate it
Then the operation is rejected
""")

story("US-31", "EP-5", "Register a bike", "service operator",
      "to register a bike with its type, usage (short reservations or plans) and terminal",
      "it can be offered to users", 3, "Must", "I2", """
Scenario: Register an e-bike
Given the terminal "Library" has a free dock
When I register an "E_BIKE" with frame number "UVS-0042" for "SHORT" use at "Library"
Then the bike is created in the state "MAINTENANCE"
And it is not available until I activate it

Scenario: Duplicate frame number
Given a bike with frame number "UVS-0042" exists
When I register another bike with that frame number
Then the registration is rejected

Scenario: Terminal is full
Given the terminal "Library" has no free dock
When I register a bike at "Library"
Then the registration is rejected with the message "terminal is full"
""")

story("US-32", "EP-5", "Manage the bike lifecycle", "service operator",
      "to activate, deactivate and retire bikes",
      "only bikes fit for use are offered to users", 5, "Must", "I3", """
Scenario: Activate a bike
Given a bike in the state "MAINTENANCE" with no open ticket
When I activate it
Then its state is "AVAILABLE"

Scenario: Deactivate an available bike
Given a bike in the state "AVAILABLE"
When I deactivate it
Then its state is "MAINTENANCE"

Scenario Outline: Invalid transitions are rejected
Given a bike in the state "<from>"
When I try to move it to "<to>"
Then the operation is rejected and the state stays "<from>"

Examples:
| from     | to        |
| IN_USE   | RETIRED   |
| RESERVED | RETIRED   |
| RETIRED  | AVAILABLE |
| IN_USE   | AVAILABLE |

Scenario: Bike with an open ticket cannot be activated
Given a bike in the state "MAINTENANCE" with an open ticket
When I activate it
Then the operation is rejected
""")

story("US-33", "EP-5", "Fleet status dashboard", "service operator",
      "a dashboard with the state of the fleet per terminal",
      "I see at a glance where action is needed", 5, "Should", "I5", [
          "Number of bikes per lifecycle state, for the fleet and per terminal; short-reservation and plan bikes apart.",
          "Terminal occupancy and docks flagged as not charging (US-09).",
          "Bikes below the reservation threshold and bikes with no telemetry for more than 5 minutes.",
          "Open maintenance tickets ordered by SLA deadline; plans flagged NOT_RETURNED.",
          "Data at most 30 seconds old.",
      ])

story("US-34", "EP-5", "Relocate bikes between terminals", "service operator",
      "to move bikes from one terminal to another",
      "bikes are where users need them", 3, "Could", "I5", [
          "Only bikes AVAILABLE or in MAINTENANCE can be relocated.",
          "Relocation to a terminal with no free dock is rejected.",
          "While in transit the bike cannot be reserved; it can again when the operator confirms its arrival.",
          "The relocation is recorded in the bike history.",
      ])

# ---------------------------------------------------------------- EP-6 maintenance (core)
story("US-35", "EP-6", "Report a problem with a bike", "end user",
      "to report a problem with the bike I am using or found at a terminal",
      "it gets fixed and nobody else gets a faulty bike", 3, "Should", "I5", [
          "I choose a category (brakes, tyre, battery, lock, lights, other) and may add a description.",
          "A safety-related report opens a HIGH ticket and removes the bike from service as soon as it is not in use.",
          "Other reports open a NORMAL ticket for the operator to triage.",
          "I can see the status of the problems I reported.",
      ])

story("US-36", "EP-6", "Open a maintenance ticket with an SLA deadline", "service operator",
      "to open a maintenance ticket for a bike, with a deadline given by the SLA",
      "repairs are tracked against what was agreed with the client", 3, "Must", "I3", """
Scenario Outline: Deadline from severity
Given the SLA is 8 hours for "HIGH" and 48 hours for "NORMAL" tickets
When I open a "<severity>" ticket at 2026-11-24 10:00
Then the ticket deadline is <deadline>

Examples:
| severity | deadline         |
| HIGH     | 2026-11-24 18:00 |
| NORMAL   | 2026-11-26 10:00 |

Scenario: Bike leaves service
Given a bike in the state "AVAILABLE"
When I open a ticket for it
Then the bike state is "MAINTENANCE"

Scenario: Bike in use
Given a bike in the state "IN_USE"
When I open a ticket for it
Then the bike moves to "MAINTENANCE" as soon as the ride ends
""")

story("US-37", "EP-6", "Assign a ticket to a technician", "service operator",
      "to assign an open ticket to a field technician",
      "someone is responsible for the repair", 2, "Must", "I3", """
Scenario: Assign a ticket
Given an open ticket with no assignee
When I assign it to the technician "Bruno Matias"
Then the ticket status is "ASSIGNED"
And it appears in that technician's work list

Scenario: Assignee must be a technician
When I assign a ticket to a user without the role "TECHNICIAN"
Then the operation is rejected
""")

story("US-38", "EP-6", "Work on and close a ticket", "field technician",
      "to see my tickets, record what I did and close them",
      "repaired bikes go back into service quickly", 3, "Must", "I4", """
Scenario: Work list ordered by deadline
Given I have 3 assigned tickets
When I open my work list
Then the tickets are ordered by SLA deadline, the nearest first

Scenario: Close a ticket
Given a ticket assigned to me
When I close it with the resolution "brake pads replaced"
Then the ticket is "CLOSED" and the time to repair is recorded
And the bike is "AVAILABLE" if it has no other open ticket

Scenario: Ticket of another technician
When I try to close a ticket assigned to another technician
Then the operation is rejected
""")

story("US-39", "EP-6", "SLA at risk and breached", "service operator",
      "tickets close to or past their deadline to stand out",
      "I act before the SLA is breached", 3, "Should", "I5", [
          "A ticket with less than 25% of its SLA time left is flagged AT_RISK.",
          "A ticket past its deadline is flagged BREACHED and stays so after it is closed.",
          "AT_RISK and BREACHED tickets come first in the operator dashboard.",
          "Breaches feed the SLA KPI of the client backoffice (US-43).",
      ])

# ---------------------------------------------------------------- EP-7 telemetry (core)
story("US-40", "EP-7", "Fleet telemetry simulator", "service operator",
      "a simulator that emits telemetry for every bike of the fleet",
      "the platform can be developed and demonstrated without real hardware", 5, "Must", "I2", """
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

Scenario: Own container
When the simulator container is stopped
Then the platform keeps serving requests with the last known bike state
""")

story("US-41", "EP-7", "Ingest telemetry through a single adapter", "service operator",
      "the platform to keep each bike's battery, position and lock state up to date from telemetry",
      "decisions are based on the real state of the fleet", 5, "Must", "I2", """
Scenario: Bike state follows telemetry
Given a registered bike "UVS-0042"
When a message reports battery 64% docked at "Library"
Then the bike shows battery 64% at the terminal "Library"

Scenario: Unknown bike
When a message arrives for a bike that is not registered
Then it is discarded and counted as rejected

Scenario: Malformed message
When a message with an invalid payload arrives
Then it is discarded without stopping the ingestion of other messages

Scenario: Out-of-order message
Given the bike's last telemetry is from 10:00:30
When a message from 10:00:10 arrives
Then the bike state is not changed

Scenario: Adapter can be replaced
Given the business logic depends only on the telemetry port
When the MQTT adapter is replaced by an in-memory adapter in tests
Then the same business scenarios pass unchanged
""")

story("US-42", "EP-7", "Fault events open tickets", "service operator",
      "fault events from telemetry to open maintenance tickets automatically",
      "faulty bikes leave service without waiting for a complaint", 3, "Should", "I4", [
          "A fault event opens a ticket with the fault code; brakes and lock are HIGH, the others NORMAL.",
          "Repeated events with the same code do not open a second ticket while the first is open.",
          "The bike moves to MAINTENANCE at once if not in use, otherwise when the ride ends.",
      ])

# ---------------------------------------------------------------- EP-8 client backoffice (core)
story("US-43", "EP-8", "Business KPIs", "client manager",
      "to follow the KPIs of the service",
      "I can check the operator is meeting the contract", 5, "Should", "I5", [
          "Utilization: share of fleet time in use, per day and bike type; plan bikes apart.",
          "Availability against the SLA: share of fleet time not in maintenance, against the 90% target.",
          "Uses per day per terminal; active plans and waiting-list length per plan and tier.",
          "Time to repair (mean and 90th percentile) and share of tickets closed within the SLA.",
          "Fines issued, paid and contested.",
          "KPIs filter by date range and are computed from recorded events.",
      ])

story("US-44", "EP-8", "Define the rules of use", "client manager",
      "to define the rules of use, plan prices and fine amounts",
      "the service follows the university's mobility policy", 5, "Must", "I4", """
Scenario: Change the maximum short reservation
Given the maximum short reservation is 120 minutes
When I set it to 90 minutes
Then new reservations longer than 90 minutes are rejected
And reservations confirmed before the change keep their period

Scenario: Restrict a bike type to a user group
When I allow "CARGO_BIKE" only for the group "STAFF"
Then a student does not see cargo bikes and cannot reserve one

Scenario: Set plan prices and semester dates
When I set the "SEMESTER" plan to 55.00 EUR and the semester end to 2027-02-05
Then new plans use the new price and end date
And active plans keep the price they paid

Scenario Outline: Invalid values
When I set "<rule>" to "<value>"
Then the change is rejected with a validation error

Examples:
| rule                        | value |
| maximum short reservation   | 0     |
| deposit                     | -5    |
| overtime fine per block     | -1    |
| terminal allowed capacity   | 99    |

Scenario: Changes are audited
When I change any rule
Then the old value, the new value, my name and the time are recorded
""")

story("US-45", "EP-8", "Technology metrics", "client manager",
      "to see technology-facing metrics of the platform",
      "I can trust the service is healthy", 3, "Should", "I5", [
          "API latency (p50, p95) and error rate (share of 5xx) for the last hour and day.",
          "Telemetry lag and number of bikes with stale telemetry.",
          "The same metrics are exposed for scraping, for dashboards and alerts.",
          "The figures match the SLOs of the Product Specification report.",
      ])

EP = {e[0]: e for e in EPICS}

# Keys given by Jira when jira-import.csv was imported on 2026-11-17 (epics first, then stories by id).
JIRA = {e[0]: f"SCRUM-{33 + i}" for i, e in enumerate(EPICS)}
JIRA.update({s["id"]: f"SCRUM-{41 + i}" for i, s in enumerate(sorted(S, key=lambda s: s["id"]))})


def statement(s):
    article = "an" if s["role"][0] in "aeiou" else "a"
    return f"As {article} {s['role']}, I want {s['want']}, so that {s['so_that']}."


def gherkin(s):
    return isinstance(s["criteria"], str)


def total(ss):
    return sum(s["points"] for s in ss)


# ---------------------------------------------------------------- Markdown
md = []
w = md.append
w("# Epics and user stories\n")
w("<!-- Generated by generate_backlog.py; edit the script, not this file. -->\n")
w("Product backlog of OmniCampus, the campus e-bike service (Jira items SCRUM-5 and SCRUM-6). "
  "Personas and scenarios are in [personas-and-scenarios.md](personas-and-scenarios.md).\n")
w("## How to read this backlog\n")
w("- **Epics EP-1 to EP-4** are the ones the team discussed. **EP-5 to EP-8** cover the rest of the "
  "common MVP core required by the assignment (operator, maintenance, telemetry, client backoffice) "
  "and are still to be confirmed by the team.")
w("- **IDs** (`EP-n`, `US-nn`) are local; the Jira key of each epic and story is shown next to its title. "
  "Use the Jira key in branch names, commits and pull requests.")
w("- **Points** are a first estimate (Fibonacci: 1, 2, 3, 5, 8), to be confirmed in planning.")
w("- **Priority** (MoSCoW): *Must* is needed for the MVP, *Should* completes it, *Could* goes if time allows.")
w("- **Acceptance criteria** of core stories are Gherkin scenarios, ready for Cucumber (practice T1); "
  "the others have a checklist that becomes Gherkin when the story enters an iteration.\n")
w("## Glossary\n")
w("| Term | Meaning |")
w("|---|---|")
for a, b in [
    ("Terminal", "A bike station on campus with charging docks. Bikes are taken from and returned to terminals."),
    ("Short reservation", "A bike reserved for a period of up to 2 hours, or used immediately, between terminals."),
    ("Rental plan", "A bike reserved continuously for one user for one month, a semester or a year."),
    ("Waiting list", "The queue of users who asked for a rental plan when no plan bike was free, ordered by priority tier and then time of request."),
    ("Fine", "An amount owed for overtime, late return, repeated no-shows or damage."),
]:
    w(f"| {a} | {b} |")
w("")
w("## Business rules assumed\n")
w("Default values proposed for discussion; the client manager can change them (US-44) unless stated otherwise.\n")
w("| Rule | Default |")
w("|---|---|")
for a, b in [
    ("Allowed email domain", "`uvs.example`"),
    ("Maximum short reservation", "120 minutes"),
    ("Reservation released if not started (no-show)", "15 minutes after the start time"),
    ("Active short reservations or rides per user", "1"),
    ("Battery threshold for reservation", "20 %"),
    ("Telemetry considered stale after", "5 minutes"),
    ("Rental plans", "MONTH 30 days, 15.00 EUR; SEMESTER until the end of the semester, 60.00 EUR; YEAR until the end of the academic year, 100.00 EUR"),
    ("Plan deposit", "50.00 EUR, refundable"),
    ("Offer validity (waiting list)", "48 hours"),
    ("Waiting list order", "priority tier 1 to 4, then time of request; plan length does not matter"),
    ("Overtime fine", "0.50 EUR per started 15 minutes, capped at 10.00 EUR per ride"),
    ("Late-return fine", "2.00 EUR per day, limited to the deposit; deposit forfeited after 30 days"),
    ("No-show fine", "2.00 EUR from the third no-show within 30 days"),
    ("Maintenance SLA (contract, not editable by the client)", "HIGH 8 hours, NORMAL 48 hours"),
    ("Fleet availability target (contract)", "90 %"),
]:
    w(f"| {a} | {b} |")
w("")
w("## Epics\n")
w("| Epic | Jira | Name | Origin | Stories | Points |")
w("|---|---|---|---|---|---|")
for e in EPICS:
    ss = [s for s in S if s["epic"] == e[0]]
    origin = "Team" if e[3] == "team" else "MVP core, to confirm"
    w(f"| {e[0]} | {JIRA[e[0]]} | {e[1]} | {origin} | {len(ss)} | {total(ss)} |")
w(f"| | | **Total** | | **{len(S)}** | **{total(S)}** |")
w("")
w("## Indicative plan per iteration\n")
w("| Iteration | Stories | Points |")
w("|---|---|---|")
for it in ["I2", "I3", "I4", "I5"]:
    ss = sorted([s for s in S if s["it"] == it], key=lambda s: s["id"])
    w(f"| {it} | {', '.join(f"{s['id']} ({JIRA[s['id']]})" for s in ss)} | {total(ss)} |")
w("")
w("*Should* and *Could* stories are the first to move to a later iteration if the measured velocity is lower than planned.\n")


def render(s):
    w(f"### {s['id']} {s['title']} ({JIRA[s['id']]})\n")
    w(statement(s) + "\n")
    w(f"**Points:** {s['points']} | **Priority:** {s['prio']} | **Iteration:** {s['it']}\n")
    w("**Acceptance criteria**\n")
    if gherkin(s):
        w("```gherkin")
        for line in s["criteria"].strip().splitlines():
            if not line or line.startswith(("Scenario", "Examples")):
                w(line)
            elif line.startswith("|"):
                w("    " + line)
            else:
                w("  " + line)
        w("```\n")
    else:
        for b in s["criteria"]:
            w(f"- {b}")
        w("")


for e in EPICS:
    w(f"## {e[0]} {e[1]} ({JIRA[e[0]]})\n")
    if e[3] == "core":
        w("*Required by the common MVP core of the assignment; to be confirmed by the team.*\n")
    w(e[2] + "\n")
    ss = [s for s in S if s["epic"] == e[0]]
    if e[0] == "EP-2":
        for key, name in FEATURES.items():
            w(f"### Feature: {name}\n")
            for s in [x for x in ss if x["feature"] == key]:
                render(s)
    else:
        for s in ss:
            render(s)

(OUT / "epics-and-user-stories.md").write_text("\n".join(md).rstrip() + "\n", encoding="utf-8")

# ---------------------------------------------------------------- Jira CSV
JIRA_PRIO = {"Must": "High", "Should": "Medium", "Could": "Low"}
with (OUT / "jira-import.csv").open("w", newline="", encoding="utf-8") as f:
    c = csv.writer(f, quoting=csv.QUOTE_ALL)
    c.writerow(["Issue Id", "Issue Type", "Summary", "Description", "Priority", "Story Points",
                "Labels", "Labels", "Labels", "Parent"])
    ids = {}
    n = 1
    for e in EPICS:
        ids[e[0]] = n
        c.writerow([n, "Epic", e[1], e[2], "Medium", "", "team-epic" if e[3] == "team" else "mvp-core",
                    "", "", ""])
        n += 1
    for s in sorted(S, key=lambda s: s["id"]):
        crit = s["criteria"].strip() if gherkin(s) else "\n".join(f"- {b}" for b in s["criteria"])
        desc = f"{statement(s)}\n\nAcceptance criteria\n\n{crit}\n\nBacklog reference: {s['id']}"
        feature = f"feature-{s['feature']}" if s["feature"] else ""
        c.writerow([n, "Story", s["title"], desc, JIRA_PRIO[s["prio"]], s["points"], s["it"],
                    s["prio"].lower(), feature, ids[s["epic"]]])
        n += 1

if __name__ == "__main__":
    print(f"{len(S)} stories, {total(S)} points")
    for it in ["I2", "I3", "I4", "I5"]:
        print(it, total([s for s in S if s["it"] == it]))
    for e in EPICS:
        print(e[0], e[1], [s["id"] for s in S if s["epic"] == e[0]])
